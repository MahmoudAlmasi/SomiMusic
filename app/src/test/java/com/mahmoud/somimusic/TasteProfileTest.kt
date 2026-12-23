package com.mahmoud.somimusic

import com.mahmoud.somimusic.ai.ListeningEvent
import com.mahmoud.somimusic.ai.TasteProfile
import com.mahmoud.somimusic.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TasteProfileTest {

    private val now = 1_766_500_000_000L

    private fun song(id: String, artist: String = "Somebody") = Song(id, "Title $id", artist, null)

    private fun event(
        id: String,
        artist: String = "Somebody",
        completion: Float = 1f,
        skipped: Boolean = false,
        liked: Boolean? = null,
        genres: List<String> = emptyList(),
        bpm: Float? = null,
    ) = ListeningEvent(id, "Title $id", artist, completion, skipped, liked, bpm, genres, "EVENING", now)

    private fun TasteProfile.order(
        candidates: List<Song>,
        current: String? = null,
        bpm: Float? = null,
        genres: (String) -> List<String> = { emptyList() },
        features: (String) -> Pair<Float?, Float?> = { null to null },
        limit: Int = candidates.size,
    ) = rank(candidates, current, bpm, null, genres, features, limit).map { it.videoId }

    private fun profile(vararg events: ListeningEvent) = TasteProfile(events.toList(), now, "EVENING")

    @Test
    fun `without a history the radio's own order stands`() {
        assertEquals(listOf("a", "b"), profile().order(listOf(song("a"), song("b"), song("c")), limit = 2))
    }

    @Test
    fun `favourite artists come first and skipped ones last`() {
        val taste = profile(
            event("x1", artist = "Loved", liked = true),
            event("x2", artist = "Avoided", completion = 0.1f, skipped = true),
        )
        assertEquals(
            listOf("loved", "neutral", "avoided"),
            taste.order(listOf(song("avoided", "Avoided"), song("neutral"), song("loved", " loved "))),
        )
    }

    @Test
    fun `a like taken back no longer counts`() {
        val taste = profile(
            event("a", completion = 0f, liked = true),
            event("a", completion = 0f, liked = false),
            event("b", completion = 0f, liked = true),
        )
        // Same artist throughout, so only the likes themselves tell them apart.
        assertEquals(listOf("b", "a"), taste.order(listOf(song("a"), song("b"))))
    }

    @Test
    fun `what just played, or was just skipped, waits`() {
        val taste = profile(event("heard"), event("skipped", completion = 0.05f, skipped = true))
        assertEquals(
            listOf("fresh", "heard", "skipped"),
            taste.order(listOf(song("skipped"), song("heard"), song("fresh"))),
        )
    }

    @Test
    fun `the playing track is never suggested again`() {
        assertEquals(listOf("b"), profile(event("z")).order(listOf(song("a"), song("b")), current = "a"))
    }

    @Test
    fun `half and double time are the same beat`() {
        val bpm = mapOf("off" to 100f, "double" to 126f, "same" to 64f)
        val order = profile(event("z", artist = "Other"))
            .order(listOf(song("off"), song("double"), song("same")), bpm = 63f, features = { bpm[it] to null })
        assertEquals("off", order.last())
    }

    @Test
    fun `genres carry over to artists never heard`() {
        val taste = profile(event("x", artist = "Known", genres = listOf("Techno")))
        val genres = mapOf("New" to listOf("techno"), "Other" to listOf("jazz"))
        assertEquals(
            listOf("n", "o"),
            taste.order(listOf(song("o", "Other"), song("n", "New")), genres = { genres[it].orEmpty() }),
        )
    }

    /** The old comparator asked again on every comparison, and the sort threw when the answers changed. */
    @Test
    fun `analysis arriving mid-sort cannot break the order`() {
        val random = Random(1)
        val candidates = List(200) { song("s$it") }
        val order = profile(event("z", artist = "Other")).order(
            candidates,
            bpm = 120f,
            features = { random.nextFloat() * 200f to random.nextFloat() },
        )
        assertEquals(candidates.map { it.videoId }.toSet(), order.toSet())
    }

    @Test
    fun `the summary names what was loved and what was skipped`() {
        val summary = profile(
            event("a", artist = "Björk", bpm = 120f),
            event("a", artist = "Björk", bpm = 122f),
            event("b", artist = "Skipped One", completion = 0.05f, skipped = true),
        ).summary()
        assertTrue(summary, "- Björk - Title a (played 2x, ~121 BPM)" in summary)
        assertTrue(summary, "- Skipped One - Title b" in summary)
    }
}
