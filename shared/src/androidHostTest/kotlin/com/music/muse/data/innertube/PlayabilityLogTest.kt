package com.music.muse.data.innertube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayabilityLogTest {

    @Test
    fun reportsClientAndReasonFromUnplayablePlayerResponse() {
        val result = PlayabilityLog.describe(
            requestJson = """{"videoId":"abcdefghijk","context":{"client":{"clientName":"WEB_REMIX"}}}""",
            responseHead = """{"responseContext":{},"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you're not a bot"}}""",
        )

        assertEquals(
            "player WEB_REMIX: LOGIN_REQUIRED — Sign in to confirm you're not a bot",
            result?.second,
        )
        assertEquals("abcdefghijk", result?.first)
    }

    @Test
    fun successfulPlayerResponseIsNotLoggedAsARefusal() {
        assertNull(
            PlayabilityLog.describe(
                requestJson = """{"videoId":"abcdefghijk","context":{"client":{"clientName":"ANDROID"}}}""",
                responseHead = """{"playabilityStatus":{"status":"OK"}}""",
            ),
        )
    }
}
