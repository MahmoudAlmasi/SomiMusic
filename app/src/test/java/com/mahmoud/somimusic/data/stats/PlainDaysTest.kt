package com.mahmoud.somimusic.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlainDaysTest {
    private fun month(vararg days: Pair<String, DayStats>) = StoredBucket(
        month = "2026-03",
        tracks = listOf(TrackEntry(id = "a", title = "Amber Lights", ms = 900, plays = 3, days = mutableMapOf(*days))),
        artists = listOf(NameEntry(name = "Nova Lane", days = mutableMapOf(*days))),
        trackDays = mapOf(*days),
    )

    @Test
    fun aDayWrittenInPersianDigitsIsFoundAgain() {
        val read = month("2026-۰۳-۱۷" to DayStats(600, 2), "2026-03-17" to DayStats(300, 1), "2026-03-18" to DayStats(5, 1))
            .withPlainDays()
        val expected = mapOf("2026-03-17" to DayStats(900, 3), "2026-03-18" to DayStats(5, 1))
        assertEquals(expected, read.tracks.single().days)
        assertEquals(expected, read.artists.single().days)
        assertEquals(expected, read.trackDays)
        assertEquals(null, read.albumDays)
    }

    @Test
    fun aMonthWithPlainDaysIsLeftAsItIs() {
        val stored = month("2026-03-17" to DayStats(300, 1))
        assertSame(stored, stored.withPlainDays())
    }
}
