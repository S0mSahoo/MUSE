package com.music.muse.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemorySharedPreferencesTest {

    @Test
    fun `values are available within the process`() {
        val prefs = InMemorySharedPreferences()
        prefs.edit()
            .putString("token", "session")
            .putBoolean("enabled", true)
            .putInt("count", 3)
            .commit()

        assertEquals("session", prefs.getString("token", null))
        assertTrue(prefs.getBoolean("enabled", false))
        assertEquals(3, prefs.getInt("count", 0))
    }

    @Test
    fun `edits remove and clear values`() {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("token", "session").putLong("time", 42L).commit()
        prefs.edit().remove("token").commit()

        assertFalse(prefs.contains("token"))
        assertEquals(42L, prefs.getLong("time", 0L))

        prefs.edit().clear().commit()
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun `string sets are copied on write and read`() {
        val prefs = InMemorySharedPreferences()
        val original = mutableSetOf("one", "two")
        prefs.edit().putStringSet("items", original).commit()
        original.add("three")

        val firstRead = prefs.getStringSet("items", null)!!
        assertEquals(setOf("one", "two"), firstRead)
        firstRead.add("four")
        assertEquals(setOf("one", "two"), prefs.getStringSet("items", null))
    }
}
