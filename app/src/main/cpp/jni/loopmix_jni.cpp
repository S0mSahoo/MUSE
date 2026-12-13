// JNI bridge for the Automix loop mix renderer (native/loopmix/).
//
// Handles are registry IDs rather than raw pointers. A short registry/entry
// lock protects acquisition and destruction; no lock is held while rendering.
// Destruction removes the ID first, then waits on the control thread for
// already-acquired calls to leave before deleting the renderer.
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <condition_variable>
#include <exception>
#include <cstddef>
#include <memory>
#include <mutex>
#include <new>
#include <unordered_map>
#include <utility>

#include "loopmix/loop_mix_renderer.h"

using muse::loopmix::Deck;
using muse::loopmix::Envelope;
using muse::loopmix::Renderer;

namespace {

struct RendererEntry {
  explicit RendererEntry(Renderer* value) : renderer(value) {}

  Renderer* renderer;
  std::mutex mutex;
  std::condition_variable idle;
  std::size_t activeCalls = 0;
  bool closing = false;
};

std::mutex gHandlesMutex;
std::unordered_map<jlong, std::shared_ptr<RendererEntry>> gHandles;
std::atomic<jlong> gNextHandle{1};

// A lease pins the entry and counts an in-flight JNI call. Its lifetime must
// cover every access to Renderer, including the complete native render call.
class RendererLease {
 public:
  RendererLease() = default;
  explicit RendererLease(std::shared_ptr<RendererEntry> entry) : entry_(std::move(entry)) {}
  RendererLease(const RendererLease&) = delete;
  RendererLease& operator=(const RendererLease&) = delete;
  RendererLease(RendererLease&& other) noexcept = default;
  RendererLease& operator=(RendererLease&&) = delete;

  ~RendererLease() {
    if (!entry_) return;
    std::lock_guard<std::mutex> lock(entry_->mutex);
    if (--entry_->activeCalls == 0 && entry_->closing) entry_->idle.notify_all();
  }

  Renderer* get() const { return entry_ ? entry_->renderer : nullptr; }
  explicit operator bool() const { return get() != nullptr; }

 private:
  std::shared_ptr<RendererEntry> entry_;
};

RendererLease Acquire(jlong handle) {
  if (handle == 0) return {};
  std::lock_guard<std::mutex> registryLock(gHandlesMutex);
  const auto found = gHandles.find(handle);
  if (found == gHandles.end()) return {};

  const auto& entry = found->second;
  std::lock_guard<std::mutex> entryLock(entry->mutex);
  if (entry->closing || entry->renderer == nullptr) return {};
  ++entry->activeCalls;
  return RendererLease(entry);
}

void ThrowJavaException(JNIEnv* env, const char* className, const char* message) {
  if (env == nullptr || env->ExceptionCheck()) return;
  jclass exceptionClass = env->FindClass(className);
  if (exceptionClass == nullptr) return;  // FindClass has left its own exception pending.
  env->ThrowNew(exceptionClass, message);
  env->DeleteLocalRef(exceptionClass);
}

template <typename Call>
void GuardControlCall(JNIEnv* env, Call&& call) {
  try {
    call();
  } catch (const std::bad_alloc&) {
    ThrowJavaException(env, "java/lang/OutOfMemoryError", "LoopMix native allocation failed");
  } catch (const std::exception& failure) {
    ThrowJavaException(env, "java/lang/IllegalStateException", failure.what());
  } catch (...) {
    ThrowJavaException(env, "java/lang/RuntimeException", "Unknown LoopMix native failure");
  }
}

Deck* DeckOf(Renderer* renderer, jint index) {
  if (renderer == nullptr || index < 0 || index > 1) return nullptr;
  return &renderer->deck(index);
}

// A retired renderer or an unsupported block must not leave old PCM in the
// sink's reusable array. Clear only the validated output range and keep the
// Java array pin around this bounded write, never around DSP work.
void ClearOutput(JNIEnv* env, jfloatArray interleaved, jint offsetFrames, jint frames) {
  auto* data = static_cast<jfloat*>(env->GetPrimitiveArrayCritical(interleaved, nullptr));
  if (data == nullptr) return;
  std::fill_n(data + size_t(offsetFrames) * 2, size_t(frames) * 2, 0.f);
  env->ReleasePrimitiveArrayCritical(interleaved, data, 0);
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeCreate(JNIEnv*, jclass, jint sampleRate) {
  std::unique_ptr<Renderer> renderer;
  try {
    renderer.reset(new Renderer(sampleRate));
    auto entry = std::make_shared<RendererEntry>(renderer.get());

    std::lock_guard<std::mutex> lock(gHandlesMutex);
    jlong handle;
    do {
      handle = gNextHandle.fetch_add(1, std::memory_order_relaxed);
    } while (handle == 0 || gHandles.find(handle) != gHandles.end());

    gHandles.emplace(handle, std::move(entry));
    renderer.release();
    return handle;
  } catch (...) {
    return 0;
  }
}

JNIEXPORT void JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeDestroy(JNIEnv*, jclass, jlong handle) {
  if (handle == 0) return;

  std::shared_ptr<RendererEntry> entry;
  {
    std::lock_guard<std::mutex> registryLock(gHandlesMutex);
    const auto found = gHandles.find(handle);
    if (found == gHandles.end()) return;
    entry = found->second;
    {
      std::lock_guard<std::mutex> entryLock(entry->mutex);
      entry->closing = true;
    }
    gHandles.erase(found);
  }

  // This wait is on the caller/control thread, never on the audio callback.
  std::unique_lock<std::mutex> lock(entry->mutex);
  entry->idle.wait(lock, [&entry] { return entry->activeCalls == 0; });
  Renderer* renderer = entry->renderer;
  entry->renderer = nullptr;
  lock.unlock();
  delete renderer;
}

JNIEXPORT void JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeSetDeck(
    JNIEnv* env, jclass, jlong handle, jint index, jfloatArray left, jfloatArray right,
    jdouble regionStart, jlong loopStart, jlong loopEnd, jdouble releaseAt,
    jdoubleArray knotFrames, jdoubleArray knotPositions, jboolean runOn, jdouble stopAt,
    jdouble preroll, jfloat level) {
  auto lease = Acquire(handle);
  Deck* deck = DeckOf(lease.get(), index);
  if (deck == nullptr || left == nullptr || right == nullptr) return;
  if (knotFrames == nullptr || knotPositions == nullptr) {
    ThrowJavaException(env, "java/lang/IllegalArgumentException", "LoopMix knot arrays must not be null");
    return;
  }
  GuardControlCall(env, [&] {
    const jsize frames = std::min(env->GetArrayLength(left), env->GetArrayLength(right));
    deck->left.resize(frames);
    deck->right.resize(frames);
    env->GetFloatArrayRegion(left, 0, frames, deck->left.data());
    if (env->ExceptionCheck()) return;
    env->GetFloatArrayRegion(right, 0, frames, deck->right.data());
    if (env->ExceptionCheck()) return;
    deck->regionStart = regionStart;
    deck->loopStart = loopStart;
    deck->loopEnd = loopEnd;
    deck->releaseAt = releaseAt;
    const jsize knots = std::min(env->GetArrayLength(knotFrames), env->GetArrayLength(knotPositions));
    deck->knotTimes.resize(knots);
    deck->knotPositions.resize(knots);
    env->GetDoubleArrayRegion(knotFrames, 0, knots, deck->knotTimes.data());
    if (env->ExceptionCheck()) return;
    env->GetDoubleArrayRegion(knotPositions, 0, knots, deck->knotPositions.data());
    if (env->ExceptionCheck()) return;
    deck->runOn = runOn;
    deck->stopAt = stopAt;
    deck->preroll = preroll;
    deck->level = level;
  });
}

JNIEXPORT void JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeSetEnvelope(
    JNIEnv* env, jclass, jlong handle, jint index, jint kind, jdoubleArray times, jfloatArray values,
    jboolean exponential) {
  auto lease = Acquire(handle);
  Deck* deck = DeckOf(lease.get(), index);
  if (deck == nullptr) return;
  Envelope* envelope = kind == 0 ? &deck->gain : kind == 1 ? &deck->lowDb : kind == 2 ? &deck->highPassHz : nullptr;
  if (envelope == nullptr || times == nullptr || values == nullptr) return;
  GuardControlCall(env, [&] {
    const jsize points = std::min(env->GetArrayLength(times), env->GetArrayLength(values));
    envelope->times.resize(points);
    envelope->values.resize(points);
    env->GetDoubleArrayRegion(times, 0, points, envelope->times.data());
    if (env->ExceptionCheck()) return;
    env->GetFloatArrayRegion(values, 0, points, envelope->values.data());
    if (env->ExceptionCheck()) return;
    envelope->exponential = exponential;
  });
}

JNIEXPORT void JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativePrepare(JNIEnv* env, jclass, jlong handle) {
  auto lease = Acquire(handle);
  if (lease) GuardControlCall(env, [&] { lease.get()->prepare(); });
}

JNIEXPORT jlong JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeFirstFrame(JNIEnv*, jclass, jlong handle) {
  auto lease = Acquire(handle);
  return lease ? lease.get()->firstFrame() : 0;
}

JNIEXPORT void JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeRender(
    JNIEnv* env, jclass, jlong handle, jlong frame, jfloatArray interleaved, jint offsetFrames, jint frames) {
  if (interleaved == nullptr || frames <= 0 || offsetFrames < 0) return;
  const jsize samples = env->GetArrayLength(interleaved);
  // Stereo interleaved: two floats per frame, and the whole destination range
  // must be inside the Java array before handing it to the native renderer.
  if (offsetFrames > samples / 2 || frames > samples / 2 - offsetFrames) return;

  auto lease = Acquire(handle);
  if (!lease) {
    // A callback can already have captured an OutArm when the controller
    // disarms and closes it. The retired handle must produce silence, not leave
    // the previous callback's PCM in this reusable buffer.
    ClearOutput(env, interleaved, offsetFrames, frames);
    return;
  }

  // Render without pinning the Java array: Signalsmith may do substantial DSP work.
  // The renderer's staging buffer is allocated by prepare(), before playback starts.
  const float* rendered = lease.get()->renderToBuffer(frame, frames);
  if (rendered == nullptr) {
    // Includes blocks larger than the prepared audio contract. They are
    // rejected safely and silenced rather than replaying stale/uninitialised PCM.
    ClearOutput(env, interleaved, offsetFrames, frames);
    return;
  }

  // Keep the critical section to the bounded stereo copy only. In particular, do not
  // hold a pinned Java array while running the native audio renderer.
  auto* data = static_cast<jfloat*>(env->GetPrimitiveArrayCritical(interleaved, nullptr));
  if (data == nullptr) return;
  std::copy_n(rendered, size_t(frames) * 2, data + size_t(offsetFrames) * 2);
  env->ReleasePrimitiveArrayCritical(interleaved, data, 0);
}

JNIEXPORT void JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeSetFadeOut(JNIEnv*, jclass, jlong handle, jint index,
                                                                        jdouble trackSeconds) {
  auto lease = Acquire(handle);
  Deck* deck = DeckOf(lease.get(), index);
  if (deck == nullptr) return;
  deck->fadeOutAt.store(trackSeconds < 0 ? -1.0
                                         : deck->releasedPositionOf(trackSeconds, lease.get()->sampleRate()));
}

JNIEXPORT jdouble JNICALL
Java_com_music_muse_playback_loopmix_LoopMixRenderer_nativeHeard(JNIEnv*, jclass, jlong handle, jint index) {
  auto lease = Acquire(handle);
  Deck* deck = DeckOf(lease.get(), index);
  return deck != nullptr ? deck->heard.load() : 0.0;
}

}  // extern "C"
