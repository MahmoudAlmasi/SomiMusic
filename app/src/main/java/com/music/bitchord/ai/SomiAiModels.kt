package com.music.bitchord.ai

import android.content.Context
import com.music.bitchord.BuildConfig
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar
import com.music.bitchord.data.model.Song

@Serializable
enum class AiProvider {
    GEMINI, // Free tier via Google AI Studio
    GROQ,   // Free tier ultra-fast Llama 3.3 70B
}

@Serializable
data class ListeningEvent(
    val trackId: String,
    val title: String,
    val artist: String,
    val completionRatio: Float, // 0.0f .. 1.0f
    val skippedEarly: Boolean,
    val liked: Boolean? = null,
    val bpm: Float? = null,
    val genres: List<String> = emptyList(),
    val timeBucket: String,     // MORNING, AFTERNOON, EVENING, NIGHT
    val timestampMs: Long = System.currentTimeMillis(),
)

@Serializable
data class AiTrackRecommendation(
    val title: String,
    val artist: String,
    val reason: String = "",
    val targetBpm: Int? = null,
    val energy: String = "medium",
)

@Serializable
data class AiPlaylistResponse(
    val moodSummary: String = "",
    val tracks: List<AiTrackRecommendation> = emptyList(),
)

class SomiAiPreferences(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "somi_ai_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    init {
        val legacyKey = prefs.getString("api_key", null)
        val legacyProvider = prefs.getString("provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        val migratedKey = "api_key_${legacyProvider.lowercase()}"
        if (!legacyKey.isNullOrBlank() && prefs.getString(migratedKey, null) == null) {
            prefs.edit().putString(migratedKey, legacyKey).apply()
        }
    }

    var provider: AiProvider
        get() = runCatching {
            AiProvider.valueOf(prefs.getString("provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name)
        }.getOrDefault(AiProvider.GEMINI)
        set(value) { prefs.edit().putString("provider", value.name).apply() }

    var apiKey: String
        get() = apiKeyFor(provider)
        set(value) { setApiKeyFor(provider, value) }

    fun apiKeyFor(provider: AiProvider): String {
        val saved = prefs.getString("api_key_${provider.name.lowercase()}", null)
        return saved ?: if (provider == AiProvider.GEMINI) BuildConfig.GEMINI_API_KEY else ""
    }

    fun setApiKeyFor(provider: AiProvider, value: String) {
        prefs.edit()
            .putString("api_key_${provider.name.lowercase()}", value.trim())
            .apply()
    }

    var customModel: String
        get() = prefs.getString("custom_model", "") ?: ""
        set(value) { prefs.edit().putString("custom_model", value.trim()).apply() }

    fun activeModel(): String = customModel.ifBlank {
        when (provider) {
            AiProvider.GEMINI -> "gemini-2.5-flash"
            AiProvider.GROQ -> "llama-3.3-70b-versatile"
        }
    }
}

class SomiTasteStore(context: Context) {
    private val file = File(context.filesDir, "somi_taste_history.json")
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun recordEvent(
        trackId: String,
        title: String,
        artist: String,
        playedMs: Long,
        durationMs: Long,
        bpm: Float? = null,
        genres: List<String> = emptyList(),
    ) = withContext(Dispatchers.IO) {
        if (durationMs <= 0L) return@withContext
        val ratio = (playedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val event = ListeningEvent(
            trackId = trackId,
            title = title,
            artist = artist,
            completionRatio = ratio,
            skippedEarly = ratio < 0.25f,
            bpm = bpm,
            genres = genres,
            timeBucket = currentTimeBucket(),
        )
        appendEvent(event)
    }

    suspend fun recordFavorite(
        trackId: String,
        title: String,
        artist: String,
        liked: Boolean,
        genres: List<String> = emptyList(),
    ) = withContext(Dispatchers.IO) {
        appendEvent(
            ListeningEvent(
                trackId = trackId,
                title = title,
                artist = artist,
                completionRatio = 0f,
                skippedEarly = false,
                liked = liked,
                genres = genres,
                timeBucket = currentTimeBucket(),
            ),
        )
    }

    suspend fun rankCandidates(
        candidates: List<Song>,
        currentTrackId: String? = null,
        currentBpm: Float? = null,
        currentEnergy: Float? = null,
        genresForArtist: (String) -> List<String> = { emptyList() },
        trackFeatures: (String) -> Pair<Float?, Float?> = { null to null },
        limit: Int = candidates.size,
    ): List<Song> = withContext(Dispatchers.IO) {
        if (candidates.isEmpty() || limit <= 0) return@withContext emptyList()
        val events = mutex.withLock { readLocked() }
        if (events.isEmpty() && currentBpm == null && currentEnergy == null) {
            return@withContext candidates.take(limit)
        }

        val now = System.currentTimeMillis()
        val playbackEvents = events.filter { it.completionRatio > 0f || it.skippedEarly }
        val recentTracks = playbackEvents.takeLast(16).mapTo(HashSet()) { it.trackId }
        val recentlySkipped = events
            .filter { it.skippedEarly }
            .takeLast(16)
            .mapTo(HashSet()) { it.trackId }
        val completionCounts = events
            .filter { it.completionRatio >= 0.85f }
            .groupingBy { it.trackId }
            .eachCount()
        val latestFavoriteByTrack = events
            .filter { it.liked != null }
            .groupBy { it.trackId }
            .mapValues { (_, trackEvents) -> trackEvents.last().liked == true }

        val artistAffinity = mutableMapOf<String, Float>()
        val genreAffinity = mutableMapOf<String, Float>()
        events.forEach { event ->
            val artistKey = normalize(event.artist)
            if (artistKey.isEmpty()) return@forEach
            val ageDays = ((now - event.timestampMs).coerceAtLeast(0L) / MILLIS_PER_DAY).toFloat()
            val recency = 1f / (1f + ageDays / 14f)
            val signal = when {
                event.liked == true -> 4f
                event.skippedEarly -> -2.5f
                event.completionRatio >= 0.85f -> 1.2f
                else -> 0f
            }
            if (signal != 0f) {
                artistAffinity[artistKey] = (artistAffinity[artistKey] ?: 0f) + signal * recency
                event.genres.forEach { genre ->
                    val genreKey = normalize(genre)
                    if (genreKey.isNotEmpty()) {
                        genreAffinity[genreKey] = (genreAffinity[genreKey] ?: 0f) + signal * recency
                    }
                }
            }
            if (event.timeBucket == currentTimeBucket() && event.completionRatio >= 0.7f) {
                artistAffinity[artistKey] = (artistAffinity[artistKey] ?: 0f) + 0.25f * recency
            }
        }

        candidates.withIndex()
            .filter { it.value.videoId != currentTrackId }
            .sortedWith(
                compareByDescending<IndexedValue<Song>> { (_, song) ->
                    val id = song.videoId
                    val artist = normalize(song.artist)
                    val (candidateBpm, candidateEnergy) = trackFeatures(id)
                    val genreScore = genresForArtist(song.artist)
                        .sumOf { (genreAffinity[normalize(it)] ?: 0f).toDouble() }
                        .toFloat()
                        .coerceIn(-4f, 4f) * 0.35f
                    val tempoFlow = if (currentBpm != null && candidateBpm != null) {
                        val halfTimeDelta = kotlin.math.abs(currentBpm / 2f - candidateBpm)
                        val doubleTimeDelta = kotlin.math.abs(currentBpm - candidateBpm / 2f)
                        val delta = minOf(kotlin.math.abs(currentBpm - candidateBpm), halfTimeDelta, doubleTimeDelta)
                        (1f - delta / 45f).coerceIn(0f, 1f) * 1.5f
                    } else {
                        0f
                    }
                    val energyFlow = if (currentEnergy != null && candidateEnergy != null) {
                        (1f - kotlin.math.abs(currentEnergy - candidateEnergy)).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    (artistAffinity[artist] ?: 0f) +
                        genreScore +
                        tempoFlow +
                        energyFlow +
                        (completionCounts[id]?.coerceAtMost(4) ?: 0) * 0.35f +
                        (if (latestFavoriteByTrack[id] == true) 4f else 0f) -
                        (if (id in recentTracks) 12f else 0f) -
                        (if (id in recentlySkipped) 24f else 0f)
                }.thenBy { it.index },
            )
            .take(limit)
            .map { it.value }
    }

    private suspend fun appendEvent(event: ListeningEvent) {
        mutex.withLock {
            val current = readLocked().toMutableList()
            current.add(event)
            val trimmed = if (current.size > 250) current.takeLast(250) else current
            file.writeText(json.encodeToString(trimmed))
        }
    }

    suspend fun buildTasteSummary(): String = withContext(Dispatchers.IO) {
        val events = mutex.withLock { readLocked() }
        if (events.isEmpty()) return@withContext "No listening history recorded yet."

        val loved = events
            .filter { it.completionRatio >= 0.75f }
            .groupBy { "${it.artist} -${it.title}" }
            .entries
            .sortedByDescending { it.value.size }
            .take(15)
            .joinToString("\n") { (name, list) ->
                val avgBpm = list.mapNotNull { it.bpm }.average().takeIf { !it.isNaN() }?.toInt()
                val bpmTag = avgBpm?.let { " (~${it} BPM)" } ?: ""
                "- $name (played ${list.size}x$bpmTag)"
            }

        val skipped = events
            .filter { it.skippedEarly }
            .takeLast(12)
            .joinToString("\n") { "- ${it.artist} -${it.title}" }

        val timeNow = currentTimeBucket()
        val timeFavorites = events
            .filter { it.timeBucket == timeNow && it.completionRatio >= 0.7f }
            .takeLast(8)
            .joinToString(", ") { "${it.artist} -${it.title}" }

        buildString {
            appendLine("Current time of day: $timeNow")
            appendLine("Frequently completed / replayed tracks:")
            appendLine(loved.ifBlank { "- None yet" })
            if (timeFavorites.isNotBlank()) {
                appendLine("Tracks liked during $timeNow:$timeFavorites")
            }
            if (skipped.isNotBlank()) {
                appendLine("Recently skipped early (avoid similar vibes right now):")
                appendLine(skipped)
            }
        }
    }

    private fun readLocked(): List<ListeningEvent> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ListeningEvent>>(file.readText())
        }.getOrDefault(emptyList())
    }

    private fun normalize(value: String): String = value.trim().lowercase()

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L

        fun currentTimeBucket(): String {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return when (hour) {
                in 5..11 -> "MORNING"
                in 12..16 -> "AFTERNOON"
                in 17..21 -> "EVENING"
                else -> "NIGHT"
            }
        }
    }
}
