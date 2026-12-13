#include "loopmix/loop_mix_renderer.h"

#include <atomic>
#include <cassert>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <new>
#include <vector>


namespace {
std::atomic<bool> gTrackAllocations{false};
std::atomic<int> gTrackedAllocations{0};
}

void* operator new(std::size_t size) {
  if (gTrackAllocations.load(std::memory_order_relaxed)) gTrackedAllocations.fetch_add(1, std::memory_order_relaxed);
  if (void* memory = std::malloc(size == 0 ? 1 : size)) return memory;
  throw std::bad_alloc();
}
void* operator new[](std::size_t size) {
  if (gTrackAllocations.load(std::memory_order_relaxed)) gTrackedAllocations.fetch_add(1, std::memory_order_relaxed);
  if (void* memory = std::malloc(size == 0 ? 1 : size)) return memory;
  throw std::bad_alloc();
}
void operator delete(void* memory) noexcept { std::free(memory); }
void operator delete[](void* memory) noexcept { std::free(memory); }
void operator delete(void* memory, std::size_t) noexcept { std::free(memory); }
void operator delete[](void* memory, std::size_t) noexcept { std::free(memory); }

int main() {
  muse::loopmix::Deck deck;
  deck.left.resize(512);
  deck.right.resize(512);
  deck.loopStart = 100;
  deck.loopEnd = 200;
  deck.releaseAt = 250.75;

  // The final integer sample before the fractional release still loops.
  assert(deck.sampleAt(249) == 149);
  assert(deck.sampleAt(250) == 150);

  // The first sample after release maps to loopEnd, not loopEnd + 1.
  // Subsequent samples advance linearly without a one-sample phase jump.
  assert(deck.sampleAt(251) == 200);
  assert(deck.sampleAt(252) == 201);

  const double sampleRate = 48000.0;
  const double expected = deck.regionStart + (200.25 / sampleRate);
  assert(std::abs(deck.trackSecondsAt(251, sampleRate) - expected) < 1e-12);

  // An integral release boundary retains the exact expected mapping too.
  deck.releaseAt = 250.0;
  assert(deck.sampleAt(249) == 149);
  assert(deck.sampleAt(250) == 200);
  assert(deck.sampleAt(251) == 201);

  // The prepared active render path must not allocate. All data and output
  // storage is created before allocation tracking starts.
  muse::loopmix::Renderer renderer(48000);
  auto& renderDeck = renderer.deck(0);
  renderDeck.left.resize(48000);
  renderDeck.right.resize(48000);
  for (int i = 0; i < 48000; ++i) {
    const float sample = std::sin(float(i) * 0.03125f);
    renderDeck.left[i] = sample;
    renderDeck.right[i] = sample;
  }
  renderDeck.knotTimes = {0.0, 48000.0};
  renderDeck.knotPositions = {0.0, 48000.0};
  renderDeck.preroll = 0.0;
  renderer.prepare();

  std::vector<float> output(1024);
  gTrackedAllocations.store(0, std::memory_order_relaxed);
  gTrackAllocations.store(true, std::memory_order_release);
  renderer.render(0, output.data(), 512);
  const float* staged = renderer.renderToBuffer(512, 512);
  gTrackAllocations.store(false, std::memory_order_release);
  assert(gTrackedAllocations.load(std::memory_order_relaxed) == 0);

  // JNI staging is prepared ahead of playback and rejects oversized blocks.
  assert(staged != nullptr);
  assert(renderer.renderToBuffer(0, muse::loopmix::Renderer::kMaxRenderFrames + 1) == nullptr);

  // The direct-render oversized fallback is bounded and produces silence.
  std::vector<float> oversized(size_t(muse::loopmix::Renderer::kMaxRenderFrames + 1) * 2, 1.f);
  renderer.render(0, oversized.data(), muse::loopmix::Renderer::kMaxRenderFrames + 1);
  for (float sample : oversized) assert(sample == 0.f);
  return 0;
}
