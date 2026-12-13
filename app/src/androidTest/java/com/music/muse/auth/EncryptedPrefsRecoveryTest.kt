package com.music.muse.auth

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException

@RunWith(AndroidJUnit4::class)
class EncryptedPrefsRecoveryTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() = clearTestStores()

    @After
    fun cleanUp() = clearTestStores()

    private fun clearTestStores() {
        listOf(AUTH_STORE, AUTH_LEGACY, SECURE_STORE, LEGACY_STORE).forEach { name ->
            EncryptedPrefs.resetForTests(name)
            context.deleteSharedPreferences(name)
        }
    }

    @Test
    fun keystoreUnavailableUsesMemoryOnlyAndNeverWritesPlaintextFallback() {
        EncryptedPrefs.factoryForTests = { _, _ ->
            throw GeneralSecurityException("simulated Keystore unavailable")
        }

        val store = AuthStore(context, AUTH_STORE, AUTH_LEGACY)
        assertFalse("storage must report that credentials are not durable", store.isSecureStorageAvailable)
        assertTrue("memory-only secrets remain usable in this process", store.setSettingSecret("lastfm", "session-secret"))
        assertEquals("session-secret", store.settingSecret("lastfm"))
        assertTrue(store.hasSettingSecret("lastfm"))

        assertFalse(
            "credential must not be written to the encrypted file when opening failed",
            context.getSharedPreferences(AUTH_STORE, Context.MODE_PRIVATE).contains("setting.lastfm"),
        )
        assertFalse(
            "credential must not be written to the legacy plaintext file",
            context.getSharedPreferences(AUTH_LEGACY, Context.MODE_PRIVATE).contains("setting.lastfm"),
        )
    }

    @Test
    fun legacyCredentialsMoveOnlyAfterEncryptedDestinationVerifies() {
        context.getSharedPreferences(AUTH_LEGACY, Context.MODE_PRIVATE)
            .edit()
            .putString("cookie", "legacy-session-cookie")
            .putString("setting.lastfm", "legacy-scrobbler-secret")
            .commit()
        val memorySecureStore = InMemorySharedPreferences()
        EncryptedPrefs.factoryForTests = { _, _ -> memorySecureStore }

        val store = AuthStore(context, AUTH_STORE, AUTH_LEGACY)

        assertTrue(store.isSecureStorageAvailable)
        assertEquals("legacy-session-cookie", store.cookie)
        assertEquals("legacy-scrobbler-secret", store.settingSecret("lastfm"))
        assertFalse(
            "legacy plaintext file must be deleted only after successful readback",
            context.getSharedPreferences(AUTH_LEGACY, Context.MODE_PRIVATE).contains("cookie"),
        )
    }

    @Test
    fun unverifiableKeysetIsDiscardedAndSecureStoreIsRecreated() {
        context.getSharedPreferences(SECURE_STORE, Context.MODE_PRIVATE)
            .edit()
            .putString(EncryptedPrefs.KEYSET_ENTRY, "corrupted-keyset")
            .commit()

        var attempts = 0
        EncryptedPrefs.factoryForTests = { _, _ ->
            attempts++
            if (attempts == 1) {
                throw GeneralSecurityException("keyset authentication failed", AEADBadTagException("bad tag"))
            }
            InMemorySharedPreferences()
        }

        val secure = EncryptedPrefs.openSecure(context, SECURE_STORE)

        assertNotNull("a corrupted keyset should be recreated, not used as plaintext", secure)
        assertEquals("the invalid keyset should trigger exactly one secure recreation", 2, attempts)
        assertFalse(
            "the corrupt keyset file must be deleted before recreation",
            context.getSharedPreferences(SECURE_STORE, Context.MODE_PRIVATE)
                .contains(EncryptedPrefs.KEYSET_ENTRY),
        )
        assertTrue(secure!!.edit().putString("token", "new-secure-token").commit())
        assertEquals("new-secure-token", secure.getString("token", null))
    }

    @Test
    fun compatibilityOpenApiUsesMemoryInsteadOfLegacyPlaintext() {
        context.getSharedPreferences(LEGACY_STORE, Context.MODE_PRIVATE)
            .edit()
            .putString("existing", "legacy-secret")
            .commit()
        EncryptedPrefs.factoryForTests = { _, _ ->
            throw GeneralSecurityException("simulated Keystore unavailable")
        }

        val prefs = EncryptedPrefs.open(context, SECURE_STORE, LEGACY_STORE)
        assertNull("legacy plaintext must not be exposed through the compatibility API", prefs.getString("existing", null))
        assertTrue(prefs.edit().putString("new", "process-only-secret").commit())
        assertFalse(
            "new credentials must not be written into the legacy file",
            context.getSharedPreferences(LEGACY_STORE, Context.MODE_PRIVATE).contains("new"),
        )
    }

    @Test
    fun keystoreFailureDoesNotReturnOrReadLegacyPlaintextStore() {
        context.getSharedPreferences(LEGACY_STORE, Context.MODE_PRIVATE)
            .edit()
            .putString("token", "legacy-bearer-token")
            .commit()
        EncryptedPrefs.factoryForTests = { _, _ ->
            throw GeneralSecurityException("simulated Keystore unavailable")
        }

        val secure = EncryptedPrefs.openSecure(context, SECURE_STORE, LEGACY_STORE)

        assertNull("secure open must fail closed rather than return legacy preferences", secure)
        assertEquals(
            "legacy source remains untouched for a later verified migration",
            "legacy-bearer-token",
            context.getSharedPreferences(LEGACY_STORE, Context.MODE_PRIVATE).getString("token", null),
        )
    }

    companion object {
        private const val AUTH_STORE = "muse_phase3_test_auth_secure"
        private const val AUTH_LEGACY = "muse_phase3_test_auth_legacy"
        private const val SECURE_STORE = "muse_phase3_test_secure"
        private const val LEGACY_STORE = "muse_phase3_test_legacy"
    }
}
