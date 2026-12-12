package com.music.muse.playback

/** Lazy JNI bridge; unsupported routes/rates retain the Kotlin fallback. */
internal object NativeSpatialRenderer {
    private val loaded: Boolean by lazy {
        runCatching { System.loadLibrary("muse_spatial"); true }.getOrDefault(false)
    }
    fun create(sampleRate: Int, maxFrames: Int, lowCpuMode: Boolean): Long =
        if (loaded) runCatching { nativeCreate(sampleRate, maxFrames, lowCpuMode) }.getOrDefault(0L) else 0L
    // This is called for every PCM block: keep the success path allocation-free.
    // The library is already loaded during configure(), so only a linkage failure
    // needs the exceptional fallback path.
    fun process(handle: Long, samples: FloatArray, frameCount: Int): Boolean {
        if (handle == 0L || !loaded) return false
        return try {
            nativeProcess(handle, samples, frameCount)
        } catch (_: LinkageError) {
            false
        }
    }
    fun reset(handle: Long) {
        if (handle != 0L && loaded) runCatching { nativeReset(handle) }
    }
    fun release(handle: Long) {
        if (handle != 0L && loaded) runCatching { nativeRelease(handle) }
    }
    private external fun nativeCreate(sampleRate: Int, maxFrames: Int, lowCpuMode: Boolean): Long
    private external fun nativeProcess(handle: Long, samples: FloatArray, frameCount: Int): Boolean
    private external fun nativeReset(handle: Long)
    private external fun nativeRelease(handle: Long)
}
