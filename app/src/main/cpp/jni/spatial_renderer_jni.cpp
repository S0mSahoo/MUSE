#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <new>
#include <vector>
#include "AmbisonicBinauralizer.h"
#include "AmbisonicEncoder.h"
#include "BFormat.h"
#include "Coordinates.h"

namespace {
constexpr float kVirtualSpeakerAngle = 0.5235987755982988f;

struct SpatialEngine {
    unsigned maxFrames;
    spaudio::BFormat bFormat;
    spaudio::AmbisonicEncoder leftEncoder, rightEncoder;
    spaudio::AmbisonicBinauralizer binauralizer;
    std::vector<float> interleaved, left, right, outputLeft, outputRight;

    SpatialEngine(unsigned frames)
        : maxFrames(frames), interleaved(frames * 2), left(frames), right(frames), outputLeft(frames), outputRight(frames) {}

    bool configure(unsigned sampleRate, bool lowCpuMode) {
        if (!bFormat.Configure(1, true, maxFrames)) return false;
        if (!leftEncoder.Configure(1, true, sampleRate, 0.0f)) return false;
        if (!rightEncoder.Configure(1, true, sampleRate, 0.0f)) return false;
        spaudio::PolarPosition<float> leftPosition;
        leftPosition.azimuth = -kVirtualSpeakerAngle;
        leftPosition.elevation = 0.0f;
        leftPosition.distance = 1.0f;
        leftEncoder.SetPosition(leftPosition);
        leftEncoder.Refresh();
        spaudio::PolarPosition<float> rightPosition;
        rightPosition.azimuth = kVirtualSpeakerAngle;
        rightPosition.elevation = 0.0f;
        rightPosition.distance = 1.0f;
        rightEncoder.SetPosition(rightPosition);
        rightEncoder.Refresh();
        unsigned tailLength = 0;
        return binauralizer.Configure(1, true, sampleRate, maxFrames, tailLength, "", lowCpuMode);
    }

    bool process(float* samples, unsigned frames) {
        if (!samples || frames == 0 || frames > maxFrames) return false;
        for (unsigned i = 0; i < frames; ++i) {
            left[i] = samples[i * 2];
            right[i] = samples[i * 2 + 1];
        }
        bFormat.Reset();
        leftEncoder.ProcessAccumul(left.data(), frames, &bFormat);
        rightEncoder.ProcessAccumul(right.data(), frames, &bFormat);
        float* ears[2] = { outputLeft.data(), outputRight.data() };
        binauralizer.Process(&bFormat, ears, frames);
        for (unsigned i = 0; i < frames; ++i) {
            samples[i * 2] = outputLeft[i];
            samples[i * 2 + 1] = outputRight[i];
        }
        return true;
    }

    void reset() {
        bFormat.Reset();
        leftEncoder.Reset();
        rightEncoder.Reset();
        binauralizer.Reset();
        std::fill(left.begin(), left.end(), 0.0f);
        std::fill(right.begin(), right.end(), 0.0f);
        std::fill(outputLeft.begin(), outputLeft.end(), 0.0f);
        std::fill(outputRight.begin(), outputRight.end(), 0.0f);
    }
};

SpatialEngine* fromHandle(jlong handle) {
    return reinterpret_cast<SpatialEngine*>(static_cast<std::intptr_t>(handle));
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_music_muse_playback_NativeSpatialRenderer_nativeCreate(
    JNIEnv*, jobject, jint sampleRate, jint maxFrames, jboolean lowCpuMode) {
    if (sampleRate <= 0 || maxFrames <= 0) return 0;
    auto* engine = new (std::nothrow) SpatialEngine(static_cast<unsigned>(maxFrames));
    if (!engine) return 0;
    try {
        if (!engine->configure(static_cast<unsigned>(sampleRate), lowCpuMode == JNI_TRUE)) {
            delete engine;
            return 0;
        }
    } catch (...) {
        delete engine;
        return 0;
    }
    return static_cast<jlong>(reinterpret_cast<std::intptr_t>(engine));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_music_muse_playback_NativeSpatialRenderer_nativeProcess(
    JNIEnv* env, jobject, jlong handle, jfloatArray samples, jint frameCount) {
    auto* engine = fromHandle(handle);
    if (!engine || !samples || frameCount <= 0 ||
        static_cast<unsigned>(frameCount) > engine->maxFrames ||
        env->GetArrayLength(samples) < frameCount * 2) return JNI_FALSE;
    const jsize sampleCount = frameCount * 2;
    env->GetFloatArrayRegion(samples, 0, sampleCount, engine->interleaved.data());
    if (env->ExceptionCheck()) return JNI_FALSE;
    bool ok = false;
    try { ok = engine->process(engine->interleaved.data(), static_cast<unsigned>(frameCount)); } catch (...) {}
    if (!ok) return JNI_FALSE;
    env->SetFloatArrayRegion(samples, 0, sampleCount, engine->interleaved.data());
    return env->ExceptionCheck() ? JNI_FALSE : JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_muse_playback_NativeSpatialRenderer_nativeReset(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = fromHandle(handle)) {
        try { engine->reset(); } catch (...) {}
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_muse_playback_NativeSpatialRenderer_nativeRelease(JNIEnv*, jobject, jlong handle) {
    delete fromHandle(handle);
}
