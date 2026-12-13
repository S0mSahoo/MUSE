/*
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
package com.music.muse.auth

import org.json.JSONObject

/**
 * Persisted journal for an in-flight account transition. The complete
 * transition is stored as one preference value so a process death cannot
 * leave a partially-written from/to/timestamp tuple.
 *
 * [AuthStore] writes the begin record with a synchronous commit before any
 * account state is detached. The callback is kept injectable so restart and
 * failed-write behavior can be exercised without Android preferences.
 */
internal class AccountTransitionJournal(
    private val readRecord: () -> String?,
    private val writeRecord: (String?) -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Returns false when the target is invalid or the durable write failed. */
    fun begin(from: String?, to: String): Boolean {
        // A blank target cannot be recovered or rolled back meaningfully.
        if (to.isBlank()) return false
        return writeRecord(encode(AccountTransition(from, to, now())))
    }

    fun pending(): AccountTransition? = readRecord()?.let(::decode)

    fun hasPending(): Boolean = pending() != null

    fun clear(): Boolean = writeRecord(null)

    companion object {
        internal fun encode(transition: AccountTransition): String = JSONObject().apply {
            put("version", 1)
            put("from", transition.from ?: JSONObject.NULL)
            put("to", transition.to)
            put("startedAt", transition.startedAt)
        }.toString()

        internal fun decode(record: String): AccountTransition? = runCatching {
            val json = JSONObject(record)
            val rawFrom = json.opt("from")
            val from = if (rawFrom == null || rawFrom === JSONObject.NULL) null else rawFrom.toString()
            AccountTransition(
                from = from,
                to = json.optString("to", ""),
                startedAt = json.optLong("startedAt", 0L),
            )
        }.getOrNull()?.takeIf { it.to.isNotBlank() }
    }
}
