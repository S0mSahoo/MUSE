package com.music.muse.playback

import com.music.muse.data.YtMusicRepository
import com.music.muse.data.model.PlaybackSourceType
import com.music.muse.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBrowseContextRegistryTest {

    private fun song(id: String) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist",
        thumbnailUrl = null,
    )

    private fun context(
        id: String,
        cookie: String? = null,
        continuation: String? = null,
    ) = AutoBrowseContext(
        page = YtMusicRepository.SongPage(listOf(song(id)), continuation),
        cookie = cookie,
        source = QueueSource("Browse", PlaybackSourceType.BROWSE, "browse-folder"),
    )

    @Test
    fun `an identical browse response reuses its token`() {
        var next = 0
        val registry = AutoBrowseContextRegistry(tokenFactory = { "token-${++next}" })
        val original = context("one", cookie = "account-a")

        val first = registry.remember(original)
        val second = registry.remember(original)

        assertEquals("token-1", first)
        assertEquals(first, second)
        assertEquals(original, registry.selection("auto-browse:$first:0", "account-a").first)
    }

    @Test
    fun `remembering an existing response refreshes its MRU position`() {
        var next = 0
        val registry = AutoBrowseContextRegistry(
            maxContexts = 2,
            tokenFactory = { "token-${++next}" },
        )
        val first = context("first")
        val second = context("second")
        val third = context("third")

        val firstToken = registry.remember(first)
        val secondToken = registry.remember(second)
        assertEquals(firstToken, registry.remember(first))
        val thirdToken = registry.remember(third)

        assertEquals(first, registry.selection("auto-browse:$firstToken:0", null).first)
        assertEquals(third, registry.selection("auto-browse:$thirdToken:0", null).first)
        assertThrows(ExpiredBrowseContextException::class.java) {
            registry.selection("auto-browse:$secondToken:0", null)
        }
    }

    @Test
    fun `selection reads do not refresh the MRU eviction order`() {
        var next = 0
        val registry = AutoBrowseContextRegistry(
            maxContexts = 2,
            tokenFactory = { "token-${++next}" },
        )
        val firstToken = registry.remember(context("first"))
        val secondToken = registry.remember(context("second"))

        registry.selection("auto-browse:$firstToken:0", null)
        val thirdToken = registry.remember(context("third"))

        assertEquals(context("third"), registry.selection("auto-browse:$thirdToken:0", null).first)
        assertThrows(ExpiredBrowseContextException::class.java) {
            registry.selection("auto-browse:$firstToken:0", null)
        }
        assertEquals(context("second"), registry.selection("auto-browse:$secondToken:0", null).first)
    }

    @Test
    fun `selection validates the account cookie before the row index`() {
        val registry = AutoBrowseContextRegistry(tokenFactory = { "account-bound" })
        registry.remember(context("track", cookie = "account-a"))

        val error = assertThrows(IllegalArgumentException::class.java) {
            registry.selection("auto-browse:account-bound:99", "account-b")
        }
        assertEquals("Account changed; reopen the folder", error.message)
    }

    @Test
    fun `a null cookie remains valid for non-account browse contexts`() {
        val registry = AutoBrowseContextRegistry(tokenFactory = { "local" })
        val local = context("download", cookie = null)

        registry.remember(local)

        assertEquals(local, registry.selection("auto-browse:local:0", "signed-in-cookie").first)
    }

    @Test
    fun `invalid ids and row indexes are rejected distinctly`() {
        val registry = AutoBrowseContextRegistry(tokenFactory = { "valid" })
        registry.remember(context("track"))

        assertEquals(
            "Invalid browse id",
            assertThrows(IllegalArgumentException::class.java) {
                registry.selection("not-a-browse-id", null)
            }.message,
        )
        assertEquals(
            "Invalid browse index",
            assertThrows(IllegalArgumentException::class.java) {
                registry.selection("auto-browse:valid:1", null)
            }.message,
        )
        assertEquals(
            "Invalid browse index",
            assertThrows(IllegalArgumentException::class.java) {
                registry.selection("auto-browse:valid:-1", null)
            }.message,
        )
    }

    @Test
    fun `the context registry rejects an unusable capacity`() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            AutoBrowseContextRegistry(maxContexts = 0)
        }
        assertTrue(error.message.orEmpty().contains("positive"))
    }
}
