package com.music.muse.download

import org.junit.Assert.assertThrows
import org.junit.Test

class OfflineHlsPlaylistValidationTest {

    @Test
    fun acceptsAnUnencryptedMediaPlaylist() {
        OfflineHls.validateMediaPlaylist(
            """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:5.5,
            segment-1.m4s
            #EXT-X-ENDLIST
            """.trimIndent(),
        )
    }

    @Test
    fun acceptsExplicitMethodNoneKeyDeclarations() {
        OfflineHls.validateMediaPlaylist(
            """
            #EXTM3U
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:5.5,
            segment-1.m4s
            #EXT-X-ENDLIST
            """.trimIndent(),
        )
    }

    @Test
    fun rejectsEncryptedKeyEvenWhenAnotherKeyIsMethodNone() {
        assertThrows(IllegalStateException::class.java) {
            OfflineHls.validateMediaPlaylist(
                """
                #EXTM3U
                #EXT-X-KEY:METHOD=NONE
                #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
                #EXTINF:5.5,
                segment-1.m4s
                #EXT-X-ENDLIST
                """.trimIndent(),
            )
        }
    }

    @Test
    fun rejectsEncryptedSessionKeys() {
        assertThrows(IllegalStateException::class.java) {
            OfflineHls.validateMediaPlaylist(
                """
                #EXTM3U
                #EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI="key.bin"
                #EXTINF:5.5,
                segment-1.m4s
                """.trimIndent(),
            )
        }
    }

    @Test
    fun rejectsMasterPlaylistsBeforeDownloadingTheirVariantPlaylistAsAudio() {
        assertThrows(IllegalStateException::class.java) {
            OfflineHls.validateMediaPlaylist(
                """
                #EXTM3U
                #EXT-X-STREAM-INF:BANDWIDTH=128000
                variant.m3u8
                """.trimIndent(),
            )
        }
    }
}
