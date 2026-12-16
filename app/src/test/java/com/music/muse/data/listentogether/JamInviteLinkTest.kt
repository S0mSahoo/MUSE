package com.music.muse.data.listentogether

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JamInviteLinkTest {

    @Test
    fun acceptsHttpAndHttpsInviteServers() {
        assertEquals(
            "https://parties.example",
            JamInviteLink.parseInvite("muse://party/ABC123?server=https%3A%2F%2Fparties.example")?.serverUrl,
        )
        assertEquals(
            "http://parties.example:8080/jam",
            JamInviteLink.parseInvite("muse://party/ABC123?server=http%3A%2F%2Fparties.example%3A8080%2Fjam")?.serverUrl,
        )
    }

    @Test
    fun addsHttpsToAHostWithoutAScheme() {
        assertEquals(
            "https://parties.example:8443/jam",
            JamInviteLink.parseInvite("muse://party/ABC123?server=parties.example%3A8443%2Fjam")?.serverUrl,
        )
    }

    @Test
    fun rejectsUnsupportedSchemesInsteadOfTreatingThemAsHosts() {
        assertNull(
            JamInviteLink.parseInvite("muse://party/ABC123?server=ftp%3A%2F%2Fparties.example")?.serverUrl,
        )
        assertNull(
            JamInviteLink.parseInvite("muse://party/ABC123?server=file%3A%2F%2F%2Fetc%2Fhosts")?.serverUrl,
        )
    }

    @Test
    fun rejectsCredentialsAndInvalidPorts() {
        assertNull(
            JamInviteLink.parseInvite("muse://party/ABC123?server=https%3A%2F%2Fuser%3Apass%40parties.example")?.serverUrl,
        )
        assertNull(
            JamInviteLink.parseInvite("muse://party/ABC123?server=https%3A%2F%2Fparties.example%3A70000")?.serverUrl,
        )
    }

    @Test
    fun keepsAValidInviteCodeWhenItsOptionalServerIsInvalid() {
        val invite = JamInviteLink.parseInvite(
            "muse://party/ABC123?server=ftp%3A%2F%2Fparties.example",
        )
        assertEquals("ABC123", invite?.code)
        assertNull(invite?.serverUrl)
    }
}
