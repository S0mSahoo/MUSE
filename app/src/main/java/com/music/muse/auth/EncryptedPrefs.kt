package com.music.muse.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.music.muse.data.DebugLog as Log

/**
 * Keystore-backed preferences for credentials and other sensitive state.
 *
 * There is deliberately no disk-backed plaintext fallback. If Android Keystore
 * cannot open or create the encrypted store, callers receive no secure store
 * and may choose process-local memory instead. Legacy plaintext files are
 * imported only after an encrypted destination is available and verified.
 */
internal object EncryptedPrefs {

    private const val TAG = "Muse"

    /** Tink's own entry inside the prefs file; its presence is what makes a failed open a stale keyset. */
    internal const val KEYSET_ENTRY = "__androidx_security_crypto_encrypted_prefs_key_keyset__"

    /** One store per file per process; every failed open was a Keystore round trip. */
    private val opened = HashMap<String, SharedPreferences>()
    private val secureOpened = HashMap<String, SharedPreferences>()

    @Volatile
    internal var factoryForTests: ((Context, String) -> SharedPreferences)? = null

    /** Opens securely, or returns a process-only store; never a plaintext file. */
    @Synchronized
    fun open(context: Context, name: String, plainName: String): SharedPreferences =
        opened.getOrPut(name) {
            openSecure(context, name, plainName) ?: InMemorySharedPreferences()
        }

    /**
     * Returns null when Keystore-backed storage cannot be opened. Legacy
     * plaintext data is imported only after the encrypted write commits and
     * reads back; a failed migration leaves the source untouched for retry and
     * never exposes that source as an active preferences store.
     */
    @Synchronized
    fun openSecure(
        context: Context,
        name: String,
        plainName: String? = null,
    ): SharedPreferences? = openSecureInternal(context, name, plainName, ::create)

    @Synchronized
    internal fun resetForTests(name: String) {
        opened.remove(name)
        secureOpened.remove(name)
        factoryForTests = null
    }

    private fun openSecureInternal(
        context: Context,
        name: String,
        plainName: String?,
        factory: (Context, String) -> SharedPreferences,
    ): SharedPreferences? {
        secureOpened[name]?.let { return it }
        val appContext = context.applicationContext
        val encrypted = try {
            try {
                factory(appContext, name)
            } catch (failure: Exception) {
                val staleKeyset = isUnverifiable(failure) &&
                    appContext.getSharedPreferences(name, Context.MODE_PRIVATE).contains(KEYSET_ENTRY)
                if (!staleKeyset) throw failure
                Log.w(TAG, "$name has an unverifiable keyset (${describe(failure)}); recreating securely")
                appContext.deleteSharedPreferences(name)
                factory(appContext, name)
            }
        } catch (failure: Exception) {
            Log.w(TAG, "Secure preferences $name unavailable; no disk fallback will be used (${describe(failure)})")
            return null
        }

        if (plainName != null) {
            try {
                moveIn(appContext, plainName, encrypted, name)
            } catch (failure: Exception) {
                // Keep the legacy source intact for a later verified retry. It
                // is never returned to callers or used as an active fallback.
                Log.w(TAG, "Could not complete legacy migration into $name (${describe(failure)})")
            }
        }
        secureOpened[name] = encrypted
        return encrypted
    }

    private fun create(context: Context, name: String): SharedPreferences {
        factoryForTests?.let { return it(context, name) }
        return EncryptedSharedPreferences.create(
            context,
            name,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /**
     * Moves what an earlier fallback wrote into the encrypted store, then
     * deletes the plain file.
     *
     * Plain values win over encrypted ones: while the fallback was in use it
     * was the only store being written. The plain file is deleted only after
     * every value reads back from the encrypted store, so a failure part-way
     * leaves it as the source of truth and the next launch tries again.
     */
    private fun moveIn(context: Context, plainName: String, encrypted: SharedPreferences, name: String) {
        val entries = context.getSharedPreferences(plainName, Context.MODE_PRIVATE).all
        if (entries.isEmpty()) return
        val edit = encrypted.edit()
        for ((key, value) in entries) {
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        if (!edit.commit()) {
            Log.w(TAG, "could not write $plainName into $name; keeping the plain copy")
            return
        }
        val stored = encrypted.all
        val unmatched = entries.keys.filter { stored[it] != entries[it] }
        if (unmatched.isNotEmpty()) {
            Log.w(TAG, "${unmatched.size} of ${entries.size} entries from $plainName did not read back; keeping the plain copy")
            return
        }
        if (!context.deleteSharedPreferences(plainName)) {
            // A failed unlink must not leave credential values in a reusable
            // plaintext file. Clear and verify the legacy store as a fallback.
            val cleared = context.getSharedPreferences(plainName, Context.MODE_PRIVATE)
                .edit().clear().commit()
            if (!cleared || context.getSharedPreferences(plainName, Context.MODE_PRIVATE).all.isNotEmpty()) {
                Log.w(TAG, "could not remove the migrated plaintext values from $plainName")
                return
            }
        }
        Log.d(TAG, "moved ${entries.size} entries from $plainName into $name")
    }

    /**
     * Whether [e] says the stored keyset failed verification, which no retry
     * can change, as opposed to a Keystore that is merely unavailable.
     */
    private fun isUnverifiable(e: Throwable): Boolean = causes(e).any {
        it is javax.crypto.AEADBadTagException ||
            it is java.security.UnrecoverableKeyException ||
            it.javaClass.name.endsWith("KeyPermanentlyInvalidatedException") ||
            it.javaClass.name.endsWith("InvalidProtocolBufferException") ||
            // android.security.KeyStoreException is API 33+; matched by name so older devices never load it.
            (it.javaClass.name == "android.security.KeyStoreException" &&
                it.message.orEmpty().contains("VERIFICATION_FAILED", ignoreCase = true))
    }

    private fun describe(e: Throwable): String =
        causes(e).joinToString(" <- ") { it.javaClass.simpleName }

    private fun causes(e: Throwable): List<Throwable> =
        generateSequence(e) { it.cause?.takeIf { cause -> cause !== it } }.take(8).toList()
}

/**
 * Process-local preferences used only when Android Keystore is unavailable.
 * This deliberately has no disk backing: credentials and private source URLs
 * are never persisted in plaintext as a fallback.
 */
internal class InMemorySharedPreferences : SharedPreferences {
    private val lock = Any()
    private val values = LinkedHashMap<String, Any>()
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): MutableMap<String, *> = synchronized(lock) {
        values.mapValuesTo(LinkedHashMap()) { (_, value) -> if (value is Set<*>) value.toSet() else value }
    }
    override fun getString(key: String, defValue: String?): String? = synchronized(lock) { values[key] as? String ?: defValue }
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        synchronized(lock) { (values[key] as? Set<String>)?.toMutableSet() ?: defValues?.toMutableSet() }
    override fun getInt(key: String, defValue: Int): Int = synchronized(lock) { values[key] as? Int ?: defValue }
    override fun getLong(key: String, defValue: Long): Long = synchronized(lock) { values[key] as? Long ?: defValue }
    override fun getFloat(key: String, defValue: Float): Float = synchronized(lock) { values[key] as? Float ?: defValue }
    override fun getBoolean(key: String, defValue: Boolean): Boolean = synchronized(lock) { values[key] as? Boolean ?: defValue }
    override fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }
    override fun edit(): SharedPreferences.Editor = MemoryEditor()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) { listeners.add(listener) }
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) { listeners.remove(listener) }

    private inner class MemoryEditor : SharedPreferences.Editor {
        private val updates = LinkedHashMap<String, Any?>()
        private val removed = Any()
        private var clearRequested = false
        override fun putString(key: String, value: String?): SharedPreferences.Editor = put(key, value)
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = put(key, values?.toSet())
        override fun putInt(key: String, value: Int): SharedPreferences.Editor = put(key, value)
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = put(key, value)
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = put(key, value)
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = put(key, value)
        private fun put(key: String, value: Any?): SharedPreferences.Editor { updates[key] = value ?: removed; return this }
        override fun remove(key: String): SharedPreferences.Editor { updates[key] = removed; return this }
        override fun clear(): SharedPreferences.Editor { clearRequested = true; return this }
        override fun commit(): Boolean {
            val changed = LinkedHashSet<String>()
            synchronized(lock) {
                if (clearRequested) { changed.addAll(values.keys); values.clear() }
                updates.forEach { (key, value) ->
                    if (value === removed) {
                        if (values.remove(key) != null) changed.add(key)
                    } else if (values[key] != value) {
                        values[key] = if (value is Set<*>) value.toSet() else value!!
                        changed.add(key)
                    }
                }
            }
            changed.forEach { key -> listeners.forEach { it.onSharedPreferenceChanged(this@InMemorySharedPreferences, key) } }
            return true
        }
        override fun apply() { commit() }
    }
}
