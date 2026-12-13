package com.music.muse

import com.music.muse.download.DownloadStore
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadStoreRecoveryTest {

    @Test
    fun reclaimPartFilesRemovesOnlyIncompleteFilesInTheTargetDirectory() {
        val directory = Files.createTempDirectory("muse-download-recovery").toFile()
        try {
            val abandoned = File(directory, ".Artist - Song.flac.part").apply { writeText("partial") }
            val completed = File(directory, "Artist - Song.flac").apply { writeText("complete") }
            val nestedDirectory = File(directory, "nested.part").apply { mkdirs() }

            assertEquals(1, DownloadStore.reclaimPartFiles(directory))
            assertFalse(abandoned.exists())
            assertTrue(completed.exists())
            assertTrue(nestedDirectory.isDirectory)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun reclaimPartFilesTreatsAnUncreatedDirectoryAsEmpty() {
        val root = Files.createTempDirectory("muse-download-recovery-empty").toFile()
        try {
            val missing = File(root, "not-created")
            assertEquals(0, DownloadStore.reclaimPartFiles(missing))
            assertFalse(missing.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun mediaStoreCleanupMatchesOnlyTheExactMuseFolder() {
        assertTrue(DownloadStore.isMuseDownloadRelativePath("Music/Muse"))
        assertTrue(DownloadStore.isMuseDownloadRelativePath("Music/Muse/"))
        assertFalse(DownloadStore.isMuseDownloadRelativePath("Music/Muse Backup/"))
        assertFalse(DownloadStore.isMuseDownloadRelativePath("Podcasts/Muse/"))
        assertFalse(DownloadStore.isMuseDownloadRelativePath(null))
    }

    @Test
    fun mediaStoreQuerySupportsBothRelativePathSlashForms() {
        assertEquals(
            listOf("Music/Muse", "Music/Muse/"),
            DownloadStore.mediaStoreRelativePathCandidates().toList(),
        )
    }
}
