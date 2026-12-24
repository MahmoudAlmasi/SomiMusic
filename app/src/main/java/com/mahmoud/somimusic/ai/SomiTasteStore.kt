package com.mahmoud.somimusic.ai

import android.content.Context
import com.mahmoud.somimusic.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** One thing the listener did with a track, as it is kept on disk. */
@Serializable
internal data class ListeningEvent(
    val trackId: String,
    val title: String,
    val artist: String,
    val completionRatio: Float,
    val skippedEarly: Boolean,
    val liked: Boolean? = null,
    val bpm: Float? = null,
    val genres: List<String> = emptyList(),
    val timeBucket: String,
    val timestampMs: Long = 0L,
)

/**
 * What this listener plays through, skips and likes, kept on this device.
 *
 * One per process: the playback service writes to it while the screens read it,
 * and two copies of the same file would overwrite each other's events.
 */
class SomiTasteStore internal constructor(
    private val file: File,
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private var loaded: List<ListeningEvent>? = null

    internal fun recordListen(listen: Listen, bpm: Float?, genres: List<String>) = append(
        ListeningEvent(
            trackId = listen.song.videoId,
            title = listen.song.title,
            artist = listen.song.artist,
            completionRatio = listen.completion,
            skippedEarly = listen.skippedEarly,
            bpm = bpm,
            genres = genres,
            timeBucket = currentTimeBucket(),
            timestampMs = System.currentTimeMillis(),
        ),
    )

    fun recordFavorite(song: Song, liked: Boolean, genres: List<String>) = append(
        ListeningEvent(
            trackId = song.videoId,
            title = song.title,
            artist = song.artist,
            completionRatio = 0f,
            skippedEarly = false,
            liked = liked,
            genres = genres,
            timeBucket = currentTimeBucket(),
            timestampMs = System.currentTimeMillis(),
        ),
    )

    /** [candidates] in the order this listener is likeliest to want them; see [TasteProfile.rank]. */
    suspend fun rankCandidates(
        candidates: List<Song>,
        currentTrackId: String? = null,
        currentBpm: Float? = null,
        currentEnergy: Float? = null,
        genresForArtist: (String) -> List<String> = { emptyList() },
        trackFeatures: (String) -> Pair<Float?, Float?> = { null to null },
        limit: Int = candidates.size,
    ): List<Song> = withContext(Dispatchers.Default) {
        profile().rank(candidates, currentTrackId, currentBpm, currentEnergy, genresForArtist, trackFeatures, limit)
    }

    internal suspend fun profile(): TasteProfile = TasteProfile(lock.withLock { events() })

    private fun append(event: ListeningEvent) {
        scope.launch {
            lock.withLock {
                val events = (events() + event).takeLast(MAX_EVENTS)
                loaded = events
                save(events)
            }
        }
    }

    private suspend fun events(): List<ListeningEvent> = loaded ?: withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList())
    }.also { loaded = it }

    /**
     * Written beside the old copy and renamed over it, so a process killed
     * halfway leaves the last whole one. A full disk costs the event, no more.
     */
    private fun save(events: List<ListeningEvent>) {
        runCatching {
            val part = File(file.parentFile, "${file.name}.part")
            part.writeText(json.encodeToString(serializer, events))
            if (!part.renameTo(file)) part.delete()
        }
    }

    companion object {
        private const val MAX_EVENTS = 250
        private val serializer = ListSerializer(ListeningEvent.serializer())
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        @Volatile private var shared: SomiTasteStore? = null

        fun get(context: Context): SomiTasteStore = shared ?: synchronized(this) {
            shared ?: SomiTasteStore(
                File(context.applicationContext.filesDir, "somi_taste_history.json"),
                CoroutineScope(SupervisorJob() + Dispatchers.IO),
            ).also { shared = it }
        }
    }
}
