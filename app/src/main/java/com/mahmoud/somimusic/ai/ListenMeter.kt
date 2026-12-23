package com.mahmoud.somimusic.ai

import com.mahmoud.somimusic.data.model.Song
import com.mahmoud.somimusic.data.model.durationMillis

/** One track's turn in the player, start to finish. */
internal data class Listen(
    val song: Song,
    /** How long it was actually audible, however it was sought about in. */
    val playedMs: Long,
    val lengthMs: Long,
    /** The queue moved on by itself, rather than being told to. */
    val playedOut: Boolean,
) {
    val completion: Float
        get() = if (playedOut) 1f else (playedMs.toFloat() / lengthMs).coerceIn(0f, 1f)

    /**
     * Turned away from rather than listened to. A share of the length alone
     * would call ten minutes of an hour-long mix a skip.
     */
    val skippedEarly: Boolean
        get() = !playedOut && completion < 0.25f && playedMs < 60_000L
}

/**
 * Measures each [Listen] from the playback service's own sampler.
 *
 * The service is the one part of the app that is still there when a track ends:
 * most listening happens with the screen off, and a meter in the UI saw such a
 * track stop where the screen did, then filed a song played to its end as one
 * skipped in its first seconds.
 *
 * Counts the time between ticks, which only come while audio does, so a pause
 * adds nothing and seeking can't inflate it.
 */
internal class ListenMeter {
    private var song: Song? = null
    private var playedMs = 0L
    private var lengthMs = 0L
    private var lastTickAt: Long? = null

    /** One tick of the sampler while [song] is audible at [positionMs]. */
    fun onTick(song: Song, lengthMs: Long, positionMs: Long, now: Long) {
        if (song.videoId != this.song?.videoId) reset()
        val last = lastTickAt
        playedMs += when {
            last != null -> (now - last).coerceIn(0L, MAX_STEP_MS)
            // The first tick arrives up to an interval after the music did.
            this.song == null -> positionMs.coerceIn(0L, TICK_MS)
            else -> 0L
        }
        this.song = song
        this.lengthMs = lengthMs.takeIf { it > 0L } ?: song.durationMillis()
        lastTickAt = now
    }

    /** Playback stopped for now; the time until the next tick is silence. */
    fun onPause() {
        lastTickAt = null
    }

    /**
     * The player has gone on to [nextId], or stopped for good. Returns what the
     * track before amounted to, or null when that says nothing: it was never
     * really heard, has no known length, or is simply being started again by the
     * player after a stream failed.
     */
    fun finish(nextId: String?, playedOut: Boolean, now: Long): Listen? {
        val song = song ?: return null
        if (!playedOut && song.videoId == nextId) return null
        lastTickAt?.let { playedMs += (now - it).coerceIn(0L, TICK_MS) }
        val listen = Listen(song, playedMs, lengthMs, playedOut)
        reset()
        return listen.takeIf { it.lengthMs > 0L && it.playedMs >= MIN_LISTEN_MS }
    }

    private fun reset() {
        song = null
        playedMs = 0L
        lengthMs = 0L
        lastTickAt = null
    }

    private companion object {
        /** The service samples every five seconds. */
        const val TICK_MS = 5_000L

        /** A late tick counts in full; the gap across a missed pause doesn't. */
        const val MAX_STEP_MS = 8_000L

        /** Less than this is somebody paging through the queue. */
        const val MIN_LISTEN_MS = 2_000L
    }
}
