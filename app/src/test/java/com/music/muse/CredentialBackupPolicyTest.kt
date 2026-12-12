package com.music.muse

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CredentialBackupPolicyTest {

    private fun rules(path: String): String = File("src/main/res/xml/$path").readText()

    /** Current credential, source-auth and party-identity preference stores. */
    private val excluded = listOf(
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
    )

    @Test
    fun `credential and session stores are excluded from backups`() {
        val backup = rules("backup_rules.xml")
        excluded.forEach { name -> assertTrue("$name missing from backup_rules", backup.contains(name)) }
    }

    @Test
    fun `legacy and current extraction rules exclude credential stores`() {
        val extraction = rules("data_extraction_rules.xml")
        excluded.forEach { name -> assertTrue("$name missing from data_extraction_rules", extraction.contains(name)) }
    }

    @Test
    fun `settings stay in backup now that their credentials live in AuthStore`() {
        // AppSettings moves every credential into the encrypted AuthStore
        // (moveSecretsOutOfSettings), so the settings file itself is safe to
        // back up — excluding it would cost every user their settings on a
        // device transfer.
        listOf("backup_rules.xml", "data_extraction_rules.xml").forEach { file ->
            assertFalse("muse_settings.xml must stay in $file", rules(file).contains("muse_settings.xml"))
        }
    }
}
