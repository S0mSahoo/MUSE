package com.music.muse.playback

/**
 * A small in-memory cache whose contents belong to exactly one active account.
 *
 * [snapshot] deliberately returns expired values for same-account stale-while-
 * revalidate UI. [fresh] is the only path that treats a value as reusable without
 * a refresh. Empty values are cached too: an empty successful response is not a
 * failed request.
 *
 * Every read observes the current account. A switch clears both the previous
 * value and its failure cooldown. A request may only publish when the account
 * observed after the request still matches the account it started under.
 */
internal class AccountScopedBrowseCache<T>(
    private val ttlMs: Long,
    private val failureCooldownMs: Long = 0L,
) {
    private data class Entry<T>(
        val cachedAtMs: Long,
        val value: T,
    )

    private var hasAccount = false
    private var activeAccountCookie: String? = null
    private var entry: Entry<T>? = null
    private var failureAtMs: Long? = null

    init {
        require(ttlMs > 0) { "Cache TTL must be positive" }
        require(failureCooldownMs >= 0) { "Failure cooldown cannot be negative" }
    }

    @Synchronized
    fun snapshot(accountCookie: String?): T? {
        selectAccount(accountCookie)
        return entry?.value
    }

    @Synchronized
    fun fresh(accountCookie: String?, nowMs: Long): T? {
        selectAccount(accountCookie)
        val cached = entry ?: return null
        val age = nowMs - cached.cachedAtMs
        return cached.value.takeIf { age >= 0 && age < ttlMs }
    }

    @Synchronized
    fun isFresh(accountCookie: String?, nowMs: Long): Boolean {
        selectAccount(accountCookie)
        val cached = entry ?: return false
        val age = nowMs - cached.cachedAtMs
        return age >= 0 && age < ttlMs
    }

    /**
     * Store a response only when its request identity still matches the active
     * identity observed by the caller after the network operation.
     */
    @Synchronized
    fun putIfCurrent(
        requestAccountCookie: String?,
        currentAccountCookie: String?,
        nowMs: Long,
        value: T,
    ): Boolean {
        selectAccount(currentAccountCookie)
        if (requestAccountCookie != currentAccountCookie) return false
        entry = Entry(nowMs, value)
        failureAtMs = null
        return true
    }

    @Synchronized
    fun recordFailureIfCurrent(
        requestAccountCookie: String?,
        currentAccountCookie: String?,
        nowMs: Long,
    ): Boolean {
        selectAccount(currentAccountCookie)
        if (requestAccountCookie != currentAccountCookie) return false
        failureAtMs = nowMs
        return true
    }

    @Synchronized
    fun isFailureCoolingDown(accountCookie: String?, nowMs: Long): Boolean {
        selectAccount(accountCookie)
        if (failureCooldownMs == 0L) return false
        val failedAt = failureAtMs ?: return false
        val age = nowMs - failedAt
        return age >= 0 && age < failureCooldownMs
    }

    private fun selectAccount(accountCookie: String?) {
        if (!hasAccount || activeAccountCookie != accountCookie) {
            activeAccountCookie = accountCookie
            hasAccount = true
            entry = null
            failureAtMs = null
        }
    }
}
