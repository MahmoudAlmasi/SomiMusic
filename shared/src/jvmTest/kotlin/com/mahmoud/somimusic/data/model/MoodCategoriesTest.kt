package com.mahmoud.somimusic.data.model

import kotlin.test.Test
import kotlin.test.assertEquals

class MoodCategoriesTest {

    /** As the page looked in the United States on 23 December 2026. */
    private val page = listOf(
        MoodGenreSection(
            "Moods & moments",
            listOf(
                category("Chill", "ggMPOg1uX1JOQWZFeDByc2Jm", 0xFFA4C5FF),
                category("Christmas", "ggMPOg1uXzQ2UUV2Um13S3Jn", 0xFF00A513),
                category("Party", "ggMPOg1uX2w1aW1CRDFTSUNo", 0xFFB47BFF),
                category("Romance", "ggMPOg1uX1JCQnB2QXVYVEIz", 0xFFCC0000),
                category("Sleep", "ggMPOg1uX1MxaFQ3Z0JMZkN4", 0xFF7B3EDB),
            ),
        ),
        MoodGenreSection(
            "Genres",
            listOf(category("Bollywood & Indian", "ggMPOg1uX2hacTRJOU5KcndD", 0xFF7B3EDB), category("Jazz", "x", null)),
        ),
    )

    private fun category(title: String, params: String, color: Long?) =
        MoodGenre(title, "FEmusic_moods_and_genres_category", params, stripeColor = color)

    @Test
    fun `a mood is known by its id, and by its colour where the id is another`() {
        assertEquals(
            listOf(TopPickMood.CHILL, null, TopPickMood.PARTY, TopPickMood.LOVE, TopPickMood.SLEEP),
            page.withMoods().first().items.map { it.mood },
        )
    }

    @Test
    fun `a genre in a mood's colour is still a genre`() {
        assertEquals(listOf(null, null), page.withMoods().last().items.map { it.mood })
    }

    @Test
    fun `an empty page stays empty`() {
        assertEquals(emptyList(), emptyList<MoodGenreSection>().withMoods())
    }
}
