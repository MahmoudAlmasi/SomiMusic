package com.mahmoud.somimusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CredentialBackupPolicyTest {

    private fun rules(path: String): String = File("src/main/res/xml/$path").readText()

    /** Every credential or Keystore-bound store, and the party identity. */
    private val excluded = listOf(
        "somimusic_tester.xml",
        "somimusic_tester_secure.xml",
        "somimusic_addon_auth.xml",
        "somimusic_addon_auth_secure.xml",
        "somimusic_listen_together.xml",
        "somimusic_party_secret.xml",
        "somimusic_party_secret_plain.xml",
        "somimusic_access_session.xml",
        "somimusic_access_session_plain.xml",
        "somi_ai_secure_prefs.xml",
        "somi_ai_secure_prefs_plain.xml",
    )

    @Test
    fun `addon token and tester credentials are excluded from backups`() {
        val backup = rules("backup_rules.xml")
        excluded.forEach { name ->
            assertTrue("$name missing from backup_rules", backup.contains("path=\"$name\""))
        }
    }

    @Test
    fun `legacy and current extraction rules exclude addon credentials`() {
        val extraction = rules("data_extraction_rules.xml")
        // Once for cloud backups and once for a transfer to a new phone.
        excluded.forEach { name ->
            assertEquals("$name in data_extraction_rules", 2, extraction.split("path=\"$name\"").size - 1)
        }
    }

    @Test
    fun `settings stay in backup now that their credentials live in AuthStore`() {
        // AppSettings moves every credential into the encrypted AuthStore
        // (moveSecretsOutOfSettings), so the settings file itself is safe to
        // back up — excluding it would cost every user their settings on a
        // device transfer.
        listOf("backup_rules.xml", "data_extraction_rules.xml").forEach { file ->
            assertFalse("somimusic_settings.xml must stay in $file", rules(file).contains("somimusic_settings.xml"))
        }
    }
}
