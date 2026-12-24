package com.mahmoud.somimusic

import com.mahmoud.somimusic.data.model.inReadingOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ReadingOrderTest {
    @Test
    fun aNameAndANumberThatRunDifferentWaysAreKeptApart() {
        assertEquals("\u2068گروه شب‌تاب\u2069 · \u20682,200 min\u2069", "گروه شب‌تاب · 2,200 min".inReadingOrder())
        assertEquals("\u2068Nova Lane\u2069 · \u2068۲٬۲۰۰ دقیقه\u2069", "Nova Lane · ۲٬۲۰۰ دقیقه".inReadingOrder())
        assertEquals(
            "\u2068Album\u2069 • \u2068گروه شب‌تاب\u2069 • \u20682023\u2069",
            "Album • گروه شب‌تاب • 2023".inReadingOrder(),
        )
    }

    @Test
    fun aLineThatRunsOneWayIsLeftAlone() {
        for (line in listOf("", "Nova Lane", "Nova Lane · 2,200 min", "گروه شب‌تاب", "گروه شب‌تاب · ۲٬۲۰۰ دقیقه")) {
            assertSame(line, line.inReadingOrder())
        }
    }
}
