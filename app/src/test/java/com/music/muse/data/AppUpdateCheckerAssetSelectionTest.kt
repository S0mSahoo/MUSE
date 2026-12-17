package com.music.muse.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdateCheckerAssetSelectionTest {

    private fun asset(
        name: String,
        url: String = "https://download.example/$name",
        state: String = "uploaded",
        digest: String? = null,
        size: Long = 123L,
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("browser_download_url", url)
        put("state", state)
        digest?.let { put("digest", it) }
        put("size", size)
    }

    private fun release(vararg assets: JsonObject): JsonObject = buildJsonObject {
        putJsonArray("assets") { assets.forEach(::add) }
    }

    @Test
    fun `latest release endpoint is the repository GitHub Releases API`() {
        assertEquals(
            "https://api.github.com/repos/S0mSahoo/MUSE/releases/latest",
            AppUpdateChecker.LATEST_RELEASE_URL,
        )
    }

    @Test
    fun `prefers the first supported ABI APK and carries digest and size`() {
        val expectedDigest = "a".repeat(64)
        val result = AppUpdateChecker.selectUpdateApk(
            release(
                asset("Muse-1.11.0.apk"),
                asset("Muse-1.11.0_x86_64.apk"),
                asset("Muse-1.11.0_arm64-v8a.apk", digest = "sha256:$expectedDigest"),
            ),
            supportedAbis = listOf("arm64-v8a", "x86_64"),
            prefix = "Muse-",
        )

        assertEquals("Muse-1.11.0_arm64-v8a.apk", result?.name)
        assertEquals(expectedDigest, result?.sha256)
        assertEquals(123L, result?.size)
    }

    @Test
    fun `falls back to universal APK when no supported ABI split exists`() {
        val result = AppUpdateChecker.selectUpdateApk(
            release(
                asset("Muse-1.11.0.apk"),
                asset("Muse-1.11.0_x86_64.apk"),
            ),
            supportedAbis = listOf("armeabi-v7a"),
            prefix = "Muse-",
        )

        assertEquals("Muse-1.11.0.apk", result?.name)
    }

    @Test
    fun `ignores unrelated assets and assets that are not uploaded`() {
        val result = AppUpdateChecker.selectUpdateApk(
            release(
                asset("model_vocals.onnx"),
                asset("other-app-1.11.0.apk"),
                asset("Muse-1.11.0.apk", state = "new"),
            ),
            supportedAbis = listOf("arm64-v8a"),
            prefix = "Muse-",
        )

        assertNull(result)
    }

    @Test
    fun `returns null when a release contains no installable Muse APK`() {
        assertNull(
            AppUpdateChecker.selectUpdateApk(
                release(asset("Muse-model.onnx")),
                supportedAbis = listOf("arm64-v8a"),
                prefix = "Muse-",
            ),
        )
    }
}
