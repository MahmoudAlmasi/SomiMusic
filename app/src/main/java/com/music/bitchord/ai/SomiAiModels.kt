package com.music.bitchord.ai

import android.content.Context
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
    val skippedEarly: Boolean,  // true if skipped under 30s
    val bpm: Float? = null,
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

    var provider: AiProvider
        get() = runCatching {
            AiProvider.valueOf(prefs.getString("provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name)
        }.getOrDefault(AiProvider.GEMINI)
        set(value) { prefs.edit().putString("provider", value.name).apply() }

    var apiKey: String
        get() = prefs.getString("api_key", "") ?: ""
        set(value) { prefs.edit().putString("api_key", value.trim()).apply() }

    var customModel: String
        get() = prefs.getString("custom_model", "") ?: ""
        set(value) { prefs.edit().putString("custom_model", value.trim()).apply() }

    var isSmartAutoQueueEnabled: Boolean
        get() = prefs.getBoolean("smart_auto_queue", true)
        set(value) { prefs.edit().putBoolean("smart_auto_queue", value).apply() }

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
    ) = withContext(Dispatchers.IO) {
        if (durationMs <= 0L) return@withContext
        val ratio = (playedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val event = ListeningEvent(
            trackId = trackId,
            title = title,
            artist = artist,
            completionRatio = ratio,
            skippedEarly = playedMs < 30_000L && ratio < 0.35f,
            bpm = bpm,
            timeBucket = currentTimeBucket(),
        )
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

    companion object {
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
