package com.mahmoud.somimusic

import androidx.compose.ui.unit.LayoutDirection
import com.mahmoud.somimusic.ui.replay.HeadlineRun
import com.mahmoud.somimusic.ui.replay.counted
import com.mahmoud.somimusic.ui.replay.goesOn
import com.mahmoud.somimusic.ui.replay.grouped
import com.mahmoud.somimusic.ui.replay.sentence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** What the Replay says, and which way it is read, in every language the app has. */
class ReplayWordsTest {
    @Test
    fun theLoudPartStandsWhereTheLanguagePutsIt() {
        assertEquals(
            listOf(HeadlineRun("Your ", false), HeadlineRun("Replay", true), HeadlineRun(" is ready.", false)),
            sentence("Your *Replay* is ready."),
        )
        assertEquals(
            listOf(HeadlineRun("بازپخش", true), HeadlineRun(" شما آماده است.", false)),
            sentence("*بازپخش* شما آماده است."),
        )
        assertEquals(listOf(HeadlineRun("Nothing loud here.", false)), sentence("Nothing loud here."))
    }

    @Test
    fun everyHeadlineHasALoudPart() {
        val files = File("src/main/res").listFiles { file -> file.name.startsWith("values") }.orEmpty()
            .map { File(it, "strings.xml") }.filter { it.exists() }
        assertTrue("Only found ${files.size} languages", files.size >= 3)
        val headline = Regex("""<(string|plurals) name="(replay_headline_\w+)">(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)
        val item = Regex("""<item[^>]*>(.*?)</item>""")
        files.forEach { file ->
            val found = headline.findAll(file.readText()).toList()
            assertEquals("${file.parentFile?.name} has other headlines", 8, found.size)
            found.forEach { match ->
                val texts = item.findAll(match.groupValues[3]).map { it.groupValues[1] }.toList()
                    .ifEmpty { listOf(match.groupValues[3]) }
                texts.forEach { text ->
                    val marks = text.count { it == '*' }
                    assertTrue("${file.parentFile?.name}: $text", marks >= 2 && marks % 2 == 0)
                }
            }
        }
    }

    @Test
    fun numbersAreWrittenAsTheLanguageWritesThem() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("12,345", grouped(12_345))
            Locale.setDefault(Locale.GERMANY)
            assertEquals("12.345", grouped(12_345))
            Locale.setDefault(Locale.forLanguageTag("fa"))
            assertEquals("۱۲٬۳۴۵", grouped(12_345))
            assertEquals("۲۰۲۶", counted(2026))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun aTapGoesOnFromTheSideReadingRunsTo() {
        assertTrue(goesOn(900f, 1_000, LayoutDirection.Ltr))
        assertTrue(goesOn(500f, 1_000, LayoutDirection.Ltr))
        assertFalse(goesOn(100f, 1_000, LayoutDirection.Ltr))
        assertTrue(goesOn(100f, 1_000, LayoutDirection.Rtl))
        assertTrue(goesOn(500f, 1_000, LayoutDirection.Rtl))
        assertFalse(goesOn(900f, 1_000, LayoutDirection.Rtl))
    }
}
