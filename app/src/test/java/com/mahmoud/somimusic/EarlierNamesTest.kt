package com.mahmoud.somimusic

import org.junit.Assert.assertEquals
import org.junit.Test

class EarlierNamesTest {

    @Test
    fun `settings and playlists are renamed, and nothing else is touched`() {
        val plan = EarlierNames.plan(
            listOf("bitchord_settings.xml", "bitchord_local_playlists.xml", "replay_year.xml", "somimusic_access_session.xml"),
        )

        assertEquals(
            mapOf(
                "bitchord_settings.xml" to "somimusic_settings.xml",
                "bitchord_local_playlists.xml" to "somimusic_local_playlists.xml",
            ),
            plan.rename,
        )
        assertEquals(emptyList<String>(), plan.delete)
        assertEquals(emptySet<String>(), plan.secrets)
    }

    @Test
    fun `what is encrypted under its own name is never renamed`() {
        val plan = EarlierNames.plan(listOf("bitchord_auth.xml", "bitchord_sources.xml", "bitchord_sources_plain.xml"))

        assertEquals(emptyMap<String, String>(), plan.rename)
        assertEquals(setOf("auth", "sources"), plan.secrets)
    }

    @Test
    fun `what belonged to features that have gone is deleted`() {
        val plan = EarlierNames.plan(listOf("bitchord_tester.xml", "bitchord_addon_auth_secure.xml", "bitchord_party_secret.xml"))

        assertEquals(emptyMap<String, String>(), plan.rename)
        assertEquals(3, plan.delete.size)
    }

    @Test
    fun `an install that never had the old names has nothing to do`() {
        val plan = EarlierNames.plan(listOf("somimusic_settings.xml", "somimusic_auth.xml"))

        assertEquals(emptyMap<String, String>(), plan.rename)
        assertEquals(emptyList<String>(), plan.delete)
        assertEquals(emptySet<String>(), plan.secrets)
    }
}
