package com.music.muse

import com.music.muse.auth.GoogleAccountSession
import com.music.muse.auth.YouTubeProfile
import com.music.muse.auth.adjacentProfile
import com.music.muse.auth.accountRemovalSelection
import com.music.muse.auth.flattenedProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountSessionsTest {
    private val a = GoogleAccountSession("a", "cookie-a", profiles = listOf(
        YouTubeProfile("a-personal", "Personal"), YouTubeProfile("a-brand", "Brand"),
    ))
    private val b = GoogleAccountSession("b", "cookie-b", activeProfileId = "b-brand", profiles = listOf(
        YouTubeProfile("b-personal", "Personal"), YouTubeProfile("b-brand", "Brand"),
    ))
    private val c = GoogleAccountSession("c", "cookie-c", profiles = listOf(
        YouTubeProfile("c-personal", "Personal"),
    ))

    @Test fun `profiles retain account then profile ordering`() {
        assertEquals(listOf("a" to "a-personal", "a" to "a-brand", "b" to "b-personal", "b" to "b-brand"),
            flattenedProfiles(listOf(a, b)))
    }

    @Test fun `next previous and boundaries do not wrap`() {
        assertEquals("a" to "a-brand", adjacentProfile(listOf(a, b), "a", "a-personal", true))
        assertEquals("b" to "b-personal", adjacentProfile(listOf(a, b), "b", "b-brand", false))
        assertNull(adjacentProfile(listOf(a, b), "a", "a-personal", false))
        assertNull(adjacentProfile(listOf(a, b), "b", "b-brand", true))
    }

    @Test fun `removing an inactive account preserves the active session and profile`() {
        val accounts = listOf(a, b, c)
        val selection = accountRemovalSelection(accounts, activeAccountId = "b", removedAccountId = "c")

        assertEquals(listOf(a, b), selection.remainingAccounts)
        assertEquals(b, selection.activeSession)
        assertEquals("b-brand", selection.activeSession?.activeProfileId)
        org.junit.Assert.assertFalse(selection.activeAccountRemoved)
    }

    @Test fun `removing the active account selects the first remaining session`() {
        val selection = accountRemovalSelection(listOf(a, b), activeAccountId = "b", removedAccountId = "b")

        assertEquals(listOf(a), selection.remainingAccounts)
        assertEquals(a, selection.activeSession)
        org.junit.Assert.assertTrue(selection.activeAccountRemoved)
    }

    @Test fun `missing or stale selection falls back to first remaining account`() {
        val missing = accountRemovalSelection(listOf(a, b), activeAccountId = null, removedAccountId = "b")
        val stale = accountRemovalSelection(listOf(a, b), activeAccountId = "missing", removedAccountId = "a")

        assertEquals(a, missing.activeSession)
        assertEquals(b, stale.activeSession)
        org.junit.Assert.assertTrue(stale.activeAccountRemoved)
    }

    @Test fun `removing unknown account leaves selection unchanged`() {
        val selection = accountRemovalSelection(listOf(a, b), activeAccountId = "b", removedAccountId = "unknown")

        assertEquals(listOf(a, b), selection.remainingAccounts)
        assertEquals(b, selection.activeSession)
        org.junit.Assert.assertFalse(selection.activeAccountRemoved)
    }

    @Test fun `one profile has no adjacent profile`() {
        val only = GoogleAccountSession("a", "cookie", profiles = listOf(YouTubeProfile("p", "Personal")))
        assertNull(adjacentProfile(listOf(only), "a", "p", true))
        assertNull(adjacentProfile(listOf(only), "a", "p", false))
    }
}
