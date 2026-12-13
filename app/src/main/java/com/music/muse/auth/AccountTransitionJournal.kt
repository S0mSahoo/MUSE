/*
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
package com.music.muse.auth

import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Persisted journal for an in-flight account transition. The complete
 * transition is stored as one preference value so a process death cannot
 * leave a partially-written from/to/timestamp tuple.
 *
 * [AuthStore] writes the begin record with a synchronous commit before any
 * account state is detached. The callback is kept injectable so restart and
 * failed-write behavior can be exercised without Android preferences.
 *
 * Format: version | encoded source (or ~ for null) | encoded target | timestamp.
 * URL-safe Base64 keeps the record unambiguous without relying on Android's
 * org.json stubs, so this state machine remains testable in local JVM tests.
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
        private const val VERSION = "1"
        private const val NULL_SOURCE = "~"

        private fun encodePart(value: String): String =
            Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.toByteArray(StandardCharsets.UTF_8))

        private fun decodePart(value: String): String =
            String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)

        internal fun encode(transition: AccountTransition): String = listOf(
            VERSION,
            transition.from?.let(::encodePart) ?: NULL_SOURCE,
            encodePart(transition.to),
            transition.startedAt.toString(),
        ).joinToString("|")

        internal fun decode(record: String): AccountTransition? = runCatching {
            val fields = record.split('|')
            require(fields.size == 4 && fields[0] == VERSION)
            val from = fields[1].takeUnless { it == NULL_SOURCE }?.let(::decodePart)
            val to = decodePart(fields[2])
            val startedAt = fields[3].toLong()
            AccountTransition(from, to, startedAt)
        }.getOrNull()?.takeIf { it.to.isNotBlank() }
    }
}
