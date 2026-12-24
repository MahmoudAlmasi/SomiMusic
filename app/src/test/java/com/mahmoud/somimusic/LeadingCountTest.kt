package com.mahmoud.somimusic

import com.mahmoud.somimusic.ui.screens.leadingCount
import org.junit.Assert.assertEquals
import org.junit.Test

/** The number off an artist's header, whichever of its two languages YouTube wrote it in. */
class LeadingCountTest {
    @Test
    fun theShortFormStaysWithItsNumber() {
        assertEquals("1.2M", leadingCount("1.2M subscribers"))
        assertEquals("850K", leadingCount("850K monthly audience"))
        assertEquals("1,2\u00a0Mio.", leadingCount("1,2\u00a0Mio.\u00a0Abonnenten"))
        assertEquals("3,4 Mio.", leadingCount("3,4 Mio. monatliche Zuhörer"))
        assertEquals("850 Tsd.", leadingCount("850 Tsd. Abonnenten"))
    }

    @Test
    fun aPlainNumberIsNotRunIntoTheWordAfterIt() {
        assertEquals("850", leadingCount("850 subscribers"))
        assertEquals("12.345", leadingCount("12.345 Abonnenten"))
        assertEquals("3", leadingCount("3 Musikfans"))
    }
}
