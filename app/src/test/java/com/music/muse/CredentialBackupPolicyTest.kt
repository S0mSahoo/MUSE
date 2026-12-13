package com.music.muse

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class CredentialBackupPolicyTest {

    private val credentialStores = listOf(
        "muse_tester.xml",
        "muse_tester_secure.xml",
        "muse_addon_auth.xml",
        "muse_addon_auth_secure.xml",
        "muse_auth.xml",
        "muse_auth_plain.xml",
        "muse_sources.xml",
        "muse_sources_plain.xml",
        "muse_listen_together.xml",
        "muse_party_secret.xml",
        "muse_party_secret_plain.xml",
        "muse_drive_backup.xml",
    )

    private val localSessionStores = listOf(
        "muse_last_played.xml",
        "muse_bounded_context.xml",
        "muse_party_queue_stash.xml",
    )

    private val localSessionDirectories = listOf(
        "listening-peers/",
        "listening-synced/",
    )

    private fun document(path: String) =
        DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }.newDocumentBuilder().parse(File("src/main/res/xml/$path"))

    private fun excludedSharedPreferences(document: org.w3c.dom.Document, section: String): Set<String> {
        val parent = document.getElementsByTagName(section).item(0) as Element
        val nodes = parent.getElementsByTagName("exclude")
        return (0 until nodes.length).mapNotNull { index ->
            (nodes.item(index) as? Element)
                ?.takeIf { it.getAttribute("domain") == "sharedpref" }
                ?.getAttribute("path")
        }.toSet()
    }

    @Test
    fun legacyFullBackupExcludesEveryCredentialAndLocalSessionStore() {
        val rules = excludedSharedPreferences(document("backup_rules.xml"), "full-backup-content")
        (credentialStores + localSessionStores).forEach { name ->
            assertTrue("$name must be excluded from legacy full backup", name in rules)
        }
    }

    @Test
    fun cloudBackupAndDeviceTransferBothExcludeEveryCredentialStore() {
        val rules = document("data_extraction_rules.xml")
        val cloud = excludedSharedPreferences(rules, "cloud-backup")
        val transfer = excludedSharedPreferences(rules, "device-transfer")
        credentialStores.forEach { name ->
            assertTrue("$name must be excluded from cloud backup", name in cloud)
            assertTrue("$name must be excluded from device transfer", name in transfer)
        }
    }

    @Test
    fun localPlaybackStateIsNotRestoredFromCloudOrDeviceTransfer() {
        val rules = document("data_extraction_rules.xml")
        val cloud = excludedSharedPreferences(rules, "cloud-backup")
        val transfer = excludedSharedPreferences(rules, "device-transfer")
        localSessionStores.forEach { name ->
            assertTrue("$name must be excluded from cloud backup", name in cloud)
            assertTrue("$name must be excluded from device transfer", name in transfer)
        }
    }

    private fun excludedFileDirectories(document: org.w3c.dom.Document, section: String): Set<String> {
        val parent = document.getElementsByTagName(section).item(0) as Element
        val nodes = parent.getElementsByTagName("exclude")
        return (0 until nodes.length).mapNotNull { index ->
            (nodes.item(index) as? Element)
                ?.takeIf { it.getAttribute("domain") == "file" }
                ?.getAttribute("path")
        }.toSet()
    }

    @Test
    fun listeningSyncDirectoriesAreExcludedFromEveryBackupRoute() {
        val legacy = excludedFileDirectories(document("backup_rules.xml"), "full-backup-content")
        val rules = document("data_extraction_rules.xml")
        val cloud = excludedFileDirectories(rules, "cloud-backup")
        val transfer = excludedFileDirectories(rules, "device-transfer")
        localSessionDirectories.forEach { path ->
            assertTrue("$path must be excluded from legacy full backup", path in legacy)
            assertTrue("$path must be excluded from cloud backup", path in cloud)
            assertTrue("$path must be excluded from device transfer", path in transfer)
        }
    }

    @Test
    fun ordinarySettingsRemainEligibleForBackup() {
        val legacy = excludedSharedPreferences(document("backup_rules.xml"), "full-backup-content")
        val rules = document("data_extraction_rules.xml")
        val cloud = excludedSharedPreferences(rules, "cloud-backup")
        val transfer = excludedSharedPreferences(rules, "device-transfer")
        assertFalse("muse_settings.xml must remain backed up", "muse_settings.xml" in legacy)
        assertFalse("muse_settings.xml must remain cloud backed up", "muse_settings.xml" in cloud)
        assertFalse("muse_settings.xml must remain transferable", "muse_settings.xml" in transfer)
    }
}
