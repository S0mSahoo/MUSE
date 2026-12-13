package com.music.muse

import com.music.muse.download.DownloadStore
import org.junit.Assert.assertThrows
import org.junit.Test

class DownloadStorePublishTest {

    @Test
    fun publishedMediaStoreRowMustHaveAtLeastOneUpdatedRecord() {
        DownloadStore.requirePublishedRow(1)
    }

    @Test
    fun missingMediaStoreRowCannotBeReportedAsACompletedDownload() {
        assertThrows(IllegalStateException::class.java) {
            DownloadStore.requirePublishedRow(0)
        }
    }
}
