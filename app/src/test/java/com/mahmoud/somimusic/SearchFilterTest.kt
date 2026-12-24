package com.mahmoud.somimusic

import com.mahmoud.somimusic.data.model.SearchFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilterTest {

    @Test
    fun `library search filter defines correct params and requires auth`() {
        val filter = SearchFilter.LIBRARY
        assertEquals("agIYBA==", filter.params)
        assertTrue(filter.requiresAuth)
    }

    @Test
    fun `public catalog search filters do not require auth`() {
        val publicFilters = listOf(
            SearchFilter.ALL,
            SearchFilter.SONGS,
            SearchFilter.VIDEOS,
            SearchFilter.ALBUMS,
            SearchFilter.ARTISTS,
            SearchFilter.PLAYLISTS,
        )
        for (filter in publicFilters) {
            assertFalse("${filter.name} should not require auth", filter.requiresAuth)
        }
    }
}
