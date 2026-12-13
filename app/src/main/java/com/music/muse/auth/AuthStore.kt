package com.music.muse.auth

import android.content.Context
import android.content.SharedPreferences
import com.music.muse.data.DebugLog as Log

/**
 * Encrypted-at-rest storage for credentials.
 *
 * Two live here: the YouTube Music session cookie, and — if the user turns on
 * the Discord integration — that account's own bearer token. Neither is a
 * password: the Google one is typed into accounts.google.com inside a WebView,
 * and the Discord one is read out of a completed login session. But both grant
 * full access to their account. They share this encrypted store with the
 * scrobbler, WebDAV and SMB credentials rather than the backed-up settings.
 *
 * A restored file whose keyset this device can't unwrap is recreated. If the
 * Keystore cannot be used, this store is process-local only: credentials are
 * never written to a plaintext preference file. Credential stores are excluded
 * from cloud backup and device transfer; see the two backup rule files.
 */
class AuthStore internal constructor(
    context: Context,
    storeName: String,
    legacyName: String,
) {

    constructor(context: Context) : this(context, "muse_auth", "muse_auth_plain")

    private val securePrefs = EncryptedPrefs.openSecure(context, storeName, legacyName)

    /** False means credentials are held in process memory only and won't survive restart. */
    val isSecureStorageAvailable: Boolean
        get() = securePrefs != null

    private val prefs: SharedPreferences = securePrefs ?: InMemorySharedPreferences()

    /**
     * Writes a credential and verifies its readback. Legacy migration requests
     * a synchronous commit before deleting its old copy; routine session
     * updates retain apply() so startup and UI actions do not block on disk.
     * When Keystore is unavailable, [prefs] is process-local memory.
     */
    private fun writeCredential(
        key: String,
        value: String?,
        synchronous: Boolean = false,
    ): Boolean = try {
        val editor = prefs.edit()
        if (value.isNullOrEmpty()) editor.remove(key) else editor.putString(key, value)
        val committed = if (synchronous) editor.commit() else {
            editor.apply()
            true
        }
        if (!committed) false
        else if (value.isNullOrEmpty()) !prefs.contains(key)
        else prefs.getString(key, null) == value
    } catch (failure: Exception) {
        Log.w("Muse", "Could not persist AuthStore credential $key (${failure.javaClass.simpleName})")
        false
    }

    private val transitionJournal = AccountTransitionJournal(
        readRecord = {
            // Read the single-record format first. Older app versions used
            // three separate keys; keep accepting that shape until the next
            // successful begin/clear atomically replaces it.
            prefs.getString(KEY_PENDING_TRANSITION, null) ?: run {
                val legacyTarget = prefs.getString(KEY_PENDING_TRANSITION_TO, null)
                    ?.takeIf { it.isNotBlank() }
                legacyTarget?.let { target ->
                    AccountTransitionJournal.encode(
                        AccountTransition(
                            from = prefs.getString(KEY_PENDING_TRANSITION_FROM, null),
                            to = target,
                            startedAt = prefs.getLong(KEY_TRANSITION_STARTED_AT, 0L),
                        ),
                    )
                }
            }
        },
        writeRecord = { record ->
            val editor = prefs.edit()
            if (record == null) editor.remove(KEY_PENDING_TRANSITION)
            else editor.putString(KEY_PENDING_TRANSITION, record)
            // Remove the legacy tuple in the same editor transaction so it
            // can never shadow or outlive the new atomic record.
            editor.remove(KEY_PENDING_TRANSITION_FROM)
                .remove(KEY_PENDING_TRANSITION_TO)
                .remove(KEY_TRANSITION_STARTED_AT)
            if (record == null) {
                // A stale record is safe to replay: recovery notices that its
                // target is already active. Clearing can therefore stay async.
                editor.apply()
                true
            } else {
                // begin() is called from Dispatchers.IO. Do not start tearing
                // down the old account unless the complete record is durable.
                runCatching { editor.commit() }.getOrDefault(false)
            }
        },
    )

    var cookie: String?
        get() = prefs.getString(KEY_COOKIE, null)
        set(value) { writeCredential(KEY_COOKIE, value) }

    /**
     * The durable account registry. Credentials remain in this encrypted store;
     * the old single-cookie entry is migrated lazily so an update never logs a
     * listener out.
     */
    var sessions: List<GoogleAccountSession>
        get() {
            val saved = sessionsFromJson(prefs.getString(KEY_SESSIONS, null))
            if (saved.isNotEmpty()) return saved
            val legacy = cookie ?: return emptyList()
            val profile = YouTubeProfile(
                profileId = profileId(channelPageId, channelDataSyncId, channelName ?: "Personal"),
                name = channelName ?: "Personal",
                pageId = channelPageId,
                dataSyncId = channelDataSyncId,
                authUser = channelAuthUser,
                isBrandAccount = channelPageId != null,
            )
            return listOf(GoogleAccountSession(
                accountId = sessionId(legacy, channelDataSyncId), cookie = legacy,
                profiles = listOf(profile), activeProfileId = profile.profileId,
            )).also { replaceSessions(it) }
        }
        set(value) = replaceSessions(value)

    var activeAccountId: String?
        get() = prefs.getString(KEY_ACTIVE_ACCOUNT, null)
        set(value) = prefs.edit().putString(KEY_ACTIVE_ACCOUNT, value).apply()

    var activeProfileId: String?
        get() = prefs.getString(KEY_ACTIVE_PROFILE, null)
        set(value) = prefs.edit().putString(KEY_ACTIVE_PROFILE, value).apply()

    val activeSession: GoogleAccountSession?
        get() = sessions.firstOrNull { it.accountId == activeAccountId }
            ?: sessions.firstOrNull()

    fun replaceSessions(value: List<GoogleAccountSession>) {
        writeCredential(KEY_SESSIONS, value.toJson())
    }

    fun upsertSession(session: GoogleAccountSession, activate: Boolean = true) {
        val existing = sessions
        val index = existing.indexOfFirst { it.accountId == session.accountId }
        val next = if (index >= 0) {
            existing.toMutableList().also { it[index] = session }
        } else {
            existing + session
        }
        replaceSessions(next)
        if (activate) select(session.accountId, session.activeProfileId)
    }

    fun select(accountId: String, profileId: String?) {
        activeAccountId = accountId
        activeProfileId = profileId
    }

    fun removeAccount(accountId: String): GoogleAccountSession? {
        val currentSessions = sessions
        val previousActiveId = activeAccountId
        val selection = accountRemovalSelection(currentSessions, previousActiveId, accountId)
        replaceSessions(selection.remainingAccounts)

        val active = selection.activeSession
        // An inactive account is isolated from the live browser and request
        // session. Do not rewrite active identity state or clear WebView cookies
        // unless that active account was the one removed.
        if (selection.activeAccountRemoved || previousActiveId != active?.accountId) {
            select(active?.accountId.orEmpty(), active?.activeProfileId)
            prefs.edit().putString(KEY_COOKIE, active?.cookie).apply()
        }
        if (selection.activeAccountRemoved) BrowserSession.clearGoogleCookies()
        return active
    }

    val isSignedIn: Boolean
        get() = activeSession?.cookie?.let { hasApiSid(it) } == true

    /** The Discord account's bearer token. See DiscordRPC for why a user token. */
    var discordToken: String?
        get() = prefs.getString(KEY_DISCORD_TOKEN, null)
        set(value) { writeCredential(KEY_DISCORD_TOKEN, value) }

    /**
     * A credential that belongs to a setting: a scrobbler session key, the
     * Spotify session cookie, a lyrics API key. Kept here, beside the other
     * credentials, rather than in the settings file — that file goes into
     * Android's Auto Backup, and this one never does. Prefixed so a settings
     * key can never collide with one of this store's own.
     */
    fun settingSecret(key: String): String? = prefs.getString(SETTING_PREFIX + key, null)

    fun setSettingSecret(key: String, value: String?): Boolean =
        writeCredential(SETTING_PREFIX + key, value, synchronous = true)

    fun hasSettingSecret(key: String): Boolean =
        prefs.contains(SETTING_PREFIX + key)

    /**
     * The WebDAV server password. Encrypted like every other credential here:
     * a backup export carries the server URL and username in plain prefs, but
     * never this.
     */
    var webdavPassword: String?
        get() = prefs.getString(KEY_WEBDAV_PASSWORD, null)
        set(value) { writeCredential(KEY_WEBDAV_PASSWORD, value) }

    /**
     * The SMB share password. Encrypted like every other credential here:
     * exports carry the server, share and username in plain prefs, but never
     * this.
     */
    var smbPassword: String?
        get() = prefs.getString(KEY_SMB_PASSWORD, null)
        set(value) { writeCredential(KEY_SMB_PASSWORD, value) }

    /**
     * The channel the listener chose to act as, if they chose one.
     *
     * Stored beside the cookie rather than in the plain settings because it is
     * only meaningful with that cookie and must not outlive it: a `dataSyncId`
     * from one login, replayed under another, is answered with 401 on every
     * request. [signOut] and [onNewSession] both clear it for that reason.
     *
     * A null [channelPageId] with a [channelDataSyncId] set is a real state,
     * not an absent one — it is the account's own channel, deliberately chosen
     * over a brand channel the web player would otherwise default to.
     */
    val channelPageId: String? get() = prefs.getString(KEY_CHANNEL_PAGE_ID, null)
    val channelDataSyncId: String? get() = prefs.getString(KEY_CHANNEL_DATASYNC_ID, null)

    /** The chosen channel's display name, for the settings row. */
    val channelName: String? get() = prefs.getString(KEY_CHANNEL_NAME, null)

    /** Which Google account in the jar it belongs to; null means "as the shell says". */
    val channelAuthUser: String? get() = prefs.getString(KEY_CHANNEL_AUTH_USER, null)

    fun selectChannel(
        pageId: String?,
        dataSyncId: String?,
        name: String?,
        authUser: String? = null,
    ) = prefs.edit()
        .putString(KEY_CHANNEL_PAGE_ID, pageId)
        .putString(KEY_CHANNEL_DATASYNC_ID, dataSyncId)
        .putString(KEY_CHANNEL_NAME, name)
        .putString(KEY_CHANNEL_AUTH_USER, authUser)
        .apply()

    /**
     * The chosen channel's name, once something knows it.
     *
     * Separate from [selectChannel] because the two are learned at different
     * times: a channel picked in the in-app browser is identified by ids the
     * moment it is picked, and named only after the next account fetch comes
     * back to say what it is called.
     */
    fun setChannelName(name: String?) =
        prefs.edit().putString(KEY_CHANNEL_NAME, name).apply()

    /** Back to whichever channel YouTube Music serves by default. */
    fun clearChannel() = prefs.edit()
        .remove(KEY_CHANNEL_PAGE_ID)
        .remove(KEY_CHANNEL_DATASYNC_ID)
        .remove(KEY_CHANNEL_NAME)
        .remove(KEY_CHANNEL_AUTH_USER)
        .apply()

    /**
     * A fresh login lands here. The cookie is new, so any channel chosen under
     * the old one names an identity this session cannot act as.
     */
    fun onNewSession(cookie: String) {
        this.cookie = cookie
        clearChannel()
    }

    /**
     * Signs out of YouTube Music only — the Discord login is a separate account.
     */
    /**
     * Persisted account-transition state.
     *
     * An account switch is not instantaneous: detaching the old account's
     * session, clearing its WebView state and activating the new one are separate
     * steps, and the process can die between them. Recording which transition is
     * in flight lets the next launch finish or roll it back instead of leaving
     * two accounts' state interleaved in the shared session.
     *
     * Stored in the same encrypted prefs as the credentials, so it cannot be
     * tampered with independently of them.
     */
    fun beginTransition(from: String?, to: String) = transitionJournal.begin(from, to)

    fun clearTransition() = transitionJournal.clear()

    fun hasPendingTransition(): Boolean = transitionJournal.hasPending()

    fun pendingTransition(): AccountTransition? = transitionJournal.pending()

    fun signOut() {
        prefs.edit().remove(KEY_COOKIE).remove(KEY_SESSIONS)
            .remove(KEY_ACTIVE_ACCOUNT).remove(KEY_ACTIVE_PROFILE).apply()
        clearChannel()
        clearTransition()
        // The in-app browser keeps its own copy of the Google login, and a
        // sign-out that leaves it in place is not one: the next sign-in is
        // waved straight through as the account just signed out of, with no
        // opportunity to choose another. See [BrowserSession].
        BrowserSession.clearGoogleCookies()
    }

    companion object {
        /**
         * Whether a cookie header carries a secret Innertube requests can be
         * signed with.
         *
         * Matched on the cookie *name*, which reads as pedantry and is not. The
         * test used to be `cookie.contains("SAPISID")`, and `__Secure-3PAPISID`
         * contains "SAPISID" — so a jar holding only the `__Secure-` forms, which
         * is what a partitioned-cookie login produces, passed a check for a
         * cookie it did not have. The app then declared itself signed in and made
         * every request unsigned, which Google answers as a stranger. Library
         * reads degraded quietly and history was never written at all.
         */
        fun hasApiSid(cookieHeader: String): Boolean =
            cookieHeader.split(';').any { entry ->
                val name = entry.substringBefore('=').trim()
                val value = entry.substringAfter('=', "").trim()
                name in API_SID_NAMES && value.isNotEmpty()
            }

        private val API_SID_NAMES =
            setOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")

        private const val KEY_COOKIE = "cookie"
        private const val KEY_SESSIONS = "google_account_sessions_v2"
        private const val KEY_ACTIVE_ACCOUNT = "active_google_account_id_v2"
        private const val KEY_ACTIVE_PROFILE = "active_youtube_profile_id_v2"
        private const val KEY_CHANNEL_PAGE_ID = "channel_page_id"
        private const val KEY_CHANNEL_DATASYNC_ID = "channel_datasync_id"
        private const val KEY_CHANNEL_NAME = "channel_name"
        private const val KEY_CHANNEL_AUTH_USER = "channel_auth_user"
        private const val KEY_PENDING_TRANSITION = "pending_account_transition_v2"
        private const val KEY_PENDING_TRANSITION_FROM = "pending_transition_from"
        private const val KEY_PENDING_TRANSITION_TO = "pending_transition_to"
        private const val KEY_TRANSITION_STARTED_AT = "transition_started_at"
        private const val KEY_DISCORD_TOKEN = "discord_token"
        private const val KEY_WEBDAV_PASSWORD = "webdav_password"
        private const val KEY_SMB_PASSWORD = "smb_password"
        private const val SETTING_PREFIX = "setting."
    }
}
