package com.mahmoud.somimusic

import com.mahmoud.somimusic.data.AppUpdateChecker
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Should the project ever move, the update checker asks both addresses and takes the newest release. */
class UpdateRepoChoiceTest {

    private fun candidate(version: String, repo: String) = AppUpdateChecker.Candidate(
        release = buildJsonObject { put("html_url", JsonPrimitive("https://github.com/$repo/releases/tag/v$version")) },
        version = version,
        asset = null,
    )

    private fun repoOf(c: AppUpdateChecker.Candidate?) =
        c?.release?.get("html_url")?.toString()?.substringAfter("github.com/")?.substringBefore("/releases")

    @Test
    fun `before the move only the old repo answers`() {
        val best = AppUpdateChecker.newest(listOf(null, candidate("2.0.1", "MahmoudAlmasi/SomiMusic")))
        assertEquals("2.0.1", best?.version)
    }

    @Test
    fun `a newer release on the new repo wins`() {
        val best = AppUpdateChecker.newest(
            listOf(candidate("2.1", "MahmoudAlmasi/SomiMusic-Next"), candidate("2.0.1", "MahmoudAlmasi/SomiMusic")),
        )
        assertEquals("2.1", best?.version)
        assertEquals("MahmoudAlmasi/SomiMusic-Next", repoOf(best))
    }

    @Test
    fun `a newer release on the old repo wins too`() {
        val best = AppUpdateChecker.newest(
            listOf(candidate("2.1", "MahmoudAlmasi/SomiMusic-Next"), candidate("2.1.1", "MahmoudAlmasi/SomiMusic")),
        )
        assertEquals("2.1.1", best?.version)
    }

    @Test
    fun `the same release through the old address goes by the new repo`() {
        val best = AppUpdateChecker.newest(
            listOf(candidate("2.1", "MahmoudAlmasi/SomiMusic-Next"), candidate("2.1", "MahmoudAlmasi/SomiMusic")),
        )
        assertEquals("MahmoudAlmasi/SomiMusic-Next", repoOf(best))
    }

    @Test
    fun `a release beats the beta of the same version`() {
        val best = AppUpdateChecker.newest(
            listOf(candidate("2.1-beta1", "MahmoudAlmasi/SomiMusic-Next"), candidate("2.1", "MahmoudAlmasi/SomiMusic")),
        )
        assertEquals("2.1", best?.version)
    }

    @Test
    fun `neither repo answering offers nothing`() {
        assertNull(AppUpdateChecker.newest(listOf(null, null)))
    }
}
