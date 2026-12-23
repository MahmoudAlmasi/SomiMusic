package com.mahmoud.somimusic

import com.mahmoud.somimusic.ai.ListenMeter
import com.mahmoud.somimusic.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenMeterTest {

    private val meter = ListenMeter()
    private val first = Song("first", "First", "Artist", null, "3:20")
    private val second = Song("second", "Second", "Artist", null, "3:20")
    private val length = 200_000L

    /** Plays [song] from [from] for [ms], a tick every five seconds; returns when it stopped. */
    private fun play(song: Song, ms: Long, from: Long = 0L, position: Long = 0L): Long {
        var at = 0L
        while (at <= ms) {
            meter.onTick(song, length, position + at, from + at)
            at += 5_000L
        }
        return from + ms
    }

    @Test
    fun `a track played to its end counts in full`() {
        val end = play(first, length)
        val listen = meter.finish("second", playedOut = true, now = end)!!
        assertEquals("first", listen.song.videoId)
        assertEquals(1f, listen.completion)
        assertFalse(listen.skippedEarly)
    }

    @Test
    fun `turning away in the first seconds is a skip`() {
        val end = play(first, 20_000L)
        val listen = meter.finish("second", playedOut = false, now = end)!!
        assertEquals(20_000L, listen.playedMs)
        assertEquals(0.1f, listen.completion, 0.001f)
        assertTrue(listen.skippedEarly)
    }

    @Test
    fun `minutes of a long mix are not a skip`() {
        var at = 0L
        while (at <= 600_000L) {
            meter.onTick(first, 3_600_000L, at, at)
            at += 5_000L
        }
        val listen = meter.finish("second", playedOut = false, now = 600_000L)!!
        assertTrue(listen.completion < 0.25f)
        assertFalse(listen.skippedEarly)
    }

    @Test
    fun `a pause adds nothing`() {
        val paused = play(first, 30_000L)
        meter.onPause()
        val end = play(first, 30_000L, from = paused + 3_600_000L, position = 30_000L)
        assertEquals(60_000L, meter.finish("second", playedOut = false, now = end)!!.playedMs)
    }

    @Test
    fun `seeking ahead does not add up to a play`() {
        meter.onTick(first, length, 0L, 0L)
        meter.onTick(first, length, 190_000L, 5_000L)
        val listen = meter.finish("second", playedOut = false, now = 6_000L)!!
        assertEquals(6_000L, listen.playedMs)
        assertTrue(listen.skippedEarly)
    }

    @Test
    fun `a track restarted by the player is still the same turn`() {
        play(first, 40_000L)
        assertNull(meter.finish("first", playedOut = false, now = 40_000L))
        val end = play(first, 20_000L, from = 40_000L, position = 40_000L)
        assertEquals(60_000L, meter.finish("second", playedOut = false, now = end)!!.playedMs)
    }

    @Test
    fun `a track on repeat counts each time round`() {
        val end = play(first, length)
        assertEquals(1f, meter.finish("first", playedOut = true, now = end)!!.completion)
        val again = play(first, length, from = end)
        assertEquals(1f, meter.finish("first", playedOut = true, now = again)!!.completion)
    }

    @Test
    fun `paging through the queue records nothing`() {
        meter.onTick(first, length, 500L, 0L)
        assertNull(meter.finish("second", playedOut = false, now = 900L))
        assertNull("nothing has been heard since", meter.finish(null, playedOut = false, now = 1_000L))
    }

    @Test
    fun `an unknown length falls back to the one the track states`() {
        meter.onTick(first, 0L, 0L, 0L)
        meter.onTick(first, 0L, 5_000L, 5_000L)
        assertEquals(200_000L, meter.finish("second", playedOut = false, now = 5_000L)!!.lengthMs)
    }

    @Test
    fun `a new track never inherits the last one's time`() {
        play(first, 60_000L)
        val end = play(second, 10_000L, from = 60_000L)
        assertEquals(10_000L, meter.finish(null, playedOut = false, now = end)!!.playedMs)
    }
}
