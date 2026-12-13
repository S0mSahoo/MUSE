package com.music.muse

import com.music.muse.auth.AccountTransitionJournal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountTransitionJournalTest {

    private class Store {
        var record: String? = null
        var failWrites = false

        fun journal(now: () -> Long = { 42L }) = AccountTransitionJournal(
            readRecord = { record },
            writeRecord = { value ->
                if (failWrites) false else {
                    record = value
                    true
                }
            },
            now = now,
        )
    }

    @Test
    fun transitionSurvivesASimulatedProcessRestartAsOneRecord() {
        val store = Store()
        assertTrue(store.journal().begin("account-a", "account-b"))

        // A newly-created journal sees the complete tuple from one stored value.
        val afterRestart = store.journal().pending()!!
        assertEquals("account-a", afterRestart.from)
        assertEquals("account-b", afterRestart.to)
        assertEquals(42L, afterRestart.startedAt)
        assertTrue(store.journal().hasPending())
        assertTrue(store.record.orEmpty().contains("\"to\":\"account-b\""))
    }

    @Test
    fun clearIsVisibleToTheNextProcess() {
        val store = Store()
        assertTrue(store.journal().begin("a", "b"))
        assertTrue(store.journal().clear())
        assertNull(store.journal().pending())
        assertFalse(store.journal().hasPending())
        assertNull(store.record)
    }

    @Test
    fun blankTargetIsNotJournaled() {
        val store = Store()
        assertFalse(store.journal().begin("a", " "))
        assertNull(store.journal().pending())
    }

    @Test
    fun repeatedBeginReplacesThePreviousTransitionAtomically() {
        val store = Store()
        assertTrue(store.journal { 1L }.begin("a", "b"))
        assertTrue(store.journal { 2L }.begin("b", "c"))
        val pending = store.journal().pending()!!
        assertEquals("b", pending.from)
        assertEquals("c", pending.to)
        assertEquals(2L, pending.startedAt)
    }

    @Test
    fun failedDurableWriteDoesNotPublishAnInMemoryTransition() {
        val store = Store()
        store.failWrites = true

        assertFalse(store.journal().begin("account-a", "account-b"))
        assertNull(store.journal().pending())
    }

    @Test
    fun valuesContainingSeparatorsAndUnicodeRoundTrip() {
        val store = Store()
        assertTrue(store.journal { 99L }.begin("account|源", "target|🎵"))
        val pending = store.journal().pending()!!
        assertEquals("account|源", pending.from)
        assertEquals("target|🎵", pending.to)
        assertEquals(99L, pending.startedAt)
    }

    @Test
    fun malformedRecordDoesNotCreateARecoverableTransition() {
        val store = Store()
        store.record = "1|YQ||42"

        assertNull(store.journal().pending())
        assertFalse(store.journal().hasPending())
    }
}
