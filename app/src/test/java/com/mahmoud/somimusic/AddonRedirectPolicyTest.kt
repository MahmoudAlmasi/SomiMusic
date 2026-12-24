package com.mahmoud.somimusic

import com.mahmoud.somimusic.data.sources.addon.addonRedirectTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddonRedirectPolicyTest {

    @Test
    fun `a full address replaces the current one`() {
        assertEquals(
            "https://other.example/collect",
            addonRedirectTarget("https://addon.example/addon/search", "https://other.example/collect"),
        )
    }

    @Test
    fun `a relative address resolves against the current one`() {
        val start = "https://addon.example/api/v1/search"
        assertEquals("https://addon.example/api/v1/next", addonRedirectTarget(start, "next"))
        assertEquals("https://addon.example/addon/search-v2", addonRedirectTarget(start, "/addon/search-v2"))
    }

    @Test
    fun `an address that is none is unusable`() {
        val start = "https://addon.example/addon"
        assertNull(addonRedirectTarget(start, "javascript:alert(1)"))
        assertNull(addonRedirectTarget(start, "http://[invalid"))
    }
}
