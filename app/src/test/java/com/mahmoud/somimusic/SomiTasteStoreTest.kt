package com.mahmoud.somimusic

import com.mahmoud.somimusic.ai.Listen
import com.mahmoud.somimusic.ai.SomiTasteStore
import com.mahmoud.somimusic.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SomiTasteStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "taste.json") }

    private fun store() = SomiTasteStore(file, CoroutineScope(Dispatchers.Unconfined))

    private fun listen(id: String, artist: String) =
        Listen(Song(id, "Title $id", artist, null), playedMs = 200_000L, lengthMs = 200_000L, playedOut = true)

    private fun rank(store: SomiTasteStore) = runBlocking {
        store.rankCandidates(listOf(Song("a", "A", "Other", null), Song("b", "B", "Loved", null))).map { it.videoId }
    }

    @Test
    fun `what one process learned the next one knows`() {
        runBlocking { store().apply { recordListen(listen("x", "Loved"), bpm = null, genres = emptyList()) }.profile() }
        assertEquals(listOf("b", "a"), rank(store()))
        assertEquals("only the finished file is left behind", listOf("taste.json"), folder.root.list()?.toList())
    }

    @Test
    fun `a damaged file starts over instead of failing`() {
        file.writeText("[{\"trackId\":")
        assertEquals(listOf("a", "b"), rank(store()))
        runBlocking { store().apply { recordListen(listen("x", "Loved"), bpm = null, genres = emptyList()) }.profile() }
        assertEquals(listOf("b", "a"), rank(store()))
    }

    @Test
    fun `only the latest events are kept`() {
        val store = store()
        repeat(300) { store.recordListen(listen("t$it", "Artist $it"), bpm = null, genres = emptyList()) }
        runBlocking { store.profile() }
        val kept = file.readText()
        assertTrue("\"t299\"" in kept)
        assertTrue("\"t50\"" in kept)
        assertFalse("\"t49\"" in kept)
    }
}
