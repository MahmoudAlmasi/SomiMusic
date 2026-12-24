package com.mahmoud.somimusic.ai

import com.mahmoud.somimusic.data.model.Song
import java.util.Calendar
import kotlin.math.abs

/** Which part of the day it is, the way a listening habit would divide it. */
internal fun currentTimeBucket(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "MORNING"
    in 12..16 -> "AFTERNOON"
    in 17..21 -> "EVENING"
    else -> "NIGHT"
}

/** What the recorded [events] add up to: an order for suggestions, and a summary for a cloud model. */
internal class TasteProfile(
    private val events: List<ListeningEvent>,
    private val now: Long = System.currentTimeMillis(),
    private val timeBucket: String = currentTimeBucket(),
) {
    private val listens = events.filter { it.completionRatio > 0f || it.skippedEarly }
    private val recentTracks = listens.takeLast(16).mapTo(HashSet()) { it.trackId }
    private val recentlySkipped = events.filter { it.skippedEarly }.takeLast(16).mapTo(HashSet()) { it.trackId }
    private val completions = events.filter { it.completionRatio >= 0.85f }.groupingBy { it.trackId }.eachCount()
    private val liked: Set<String> = events
        .filter { it.liked != null }
        .associate { it.trackId to (it.liked == true) }
        .filterValues { it }
        .keys

    private val artistAffinity = HashMap<String, Float>()
    private val genreAffinity = HashMap<String, Float>()

    init {
        for (event in events) {
            val artist = normalize(event.artist)
            if (artist.isEmpty()) continue
            val ageDays = (now - event.timestampMs).coerceAtLeast(0L) / MILLIS_PER_DAY.toFloat()
            val recency = 1f / (1f + ageDays / 14f)
            val signal = when {
                event.liked == true -> 4f
                event.skippedEarly -> -2.5f
                event.completionRatio >= 0.85f -> 1.2f
                else -> 0f
            }
            if (signal != 0f) {
                artistAffinity.merge(artist, signal * recency, Float::plus)
                event.genres.map(::normalize).filter { it.isNotEmpty() }.forEach {
                    genreAffinity.merge(it, signal * recency, Float::plus)
                }
            }
            if (event.timeBucket == timeBucket && event.completionRatio >= 0.7f) {
                artistAffinity.merge(artist, 0.25f * recency, Float::plus)
            }
        }
    }

    /**
     * [candidates] best first, as they came where nothing tells them apart.
     *
     * Each is scored exactly once, before the sort. Track analyses and genres
     * keep arriving from other threads, and a score that changed between two
     * comparisons is one the sort is entitled to throw over.
     */
    fun rank(
        candidates: List<Song>,
        currentTrackId: String?,
        currentBpm: Float?,
        currentEnergy: Float?,
        genresForArtist: (String) -> List<String>,
        trackFeatures: (String) -> Pair<Float?, Float?>,
        limit: Int,
    ): List<Song> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()
        if (events.isEmpty() && currentBpm == null && currentEnergy == null) return candidates.take(limit)
        return candidates
            .filter { it.videoId != currentTrackId }
            .map { song ->
                val (bpm, energy) = trackFeatures(song.videoId)
                song to taste(song, genresForArtist(song.artist)) +
                    tempoFlow(currentBpm, bpm) +
                    energyFlow(currentEnergy, energy)
            }
            .sortedByDescending { (_, score) -> score }
            .take(limit)
            .map { (song, _) -> song }
    }

    private fun taste(song: Song, genres: List<String>): Float {
        val id = song.videoId
        val genreScore = genres.fold(0f) { sum, genre -> sum + (genreAffinity[normalize(genre)] ?: 0f) }
        return (artistAffinity[normalize(song.artist)] ?: 0f) +
            genreScore.coerceIn(-4f, 4f) * 0.35f +
            (completions[id] ?: 0).coerceAtMost(4) * 0.35f +
            (if (id in liked) 4f else 0f) -
            (if (id in recentTracks) 12f else 0f) -
            (if (id in recentlySkipped) 24f else 0f)
    }

    /** Close in tempo, counting half and double time as the same beat. */
    private fun tempoFlow(current: Float?, candidate: Float?): Float {
        if (current == null || candidate == null) return 0f
        val delta = minOf(abs(current - candidate), abs(current / 2f - candidate), abs(current - candidate / 2f))
        return (1f - delta / 45f).coerceIn(0f, 1f) * 1.5f
    }

    private fun energyFlow(current: Float?, candidate: Float?): Float {
        if (current == null || candidate == null) return 0f
        return (1f - abs(current - candidate)).coerceIn(0f, 1f)
    }

    /** The profile in words, for a cloud model that has never met this listener. */
    fun summary(): String {
        if (events.isEmpty()) return "No listening history recorded yet."
        val loved = events
            .filter { it.completionRatio >= 0.75f }
            .groupBy { it.label() }
            .entries
            .sortedByDescending { it.value.size }
            .take(15)
            .map { (name, plays) ->
                val bpm = plays.mapNotNull { it.bpm }.takeIf { it.isNotEmpty() }?.average()?.toInt()
                "$name (played ${plays.size}x${bpm?.let { ", ~$it BPM" }.orEmpty()})"
            }
        val skipped = events.filter { it.skippedEarly }.takeLast(12).map { it.label() }
        val atThisHour = events
            .filter { it.timeBucket == timeBucket && it.completionRatio >= 0.7f }
            .takeLast(8)
            .map { it.label() }
            .distinct()

        return buildString {
            appendLine("Current time of day: $timeBucket")
            appendLine("Often played to the end:")
            appendLine(loved.asLines().ifEmpty { "- None yet" })
            if (atThisHour.isNotEmpty()) appendLine("Played during the $timeBucket: ${atThisHour.joinToString(", ")}")
            if (skipped.isNotEmpty()) {
                appendLine("Recently skipped early (avoid similar vibes right now):")
                appendLine(skipped.asLines())
            }
        }.trimEnd()
    }

    private fun ListeningEvent.label() = "$artist - $title"

    private fun List<String>.asLines() = joinToString("\n") { "- $it" }

    private fun normalize(value: String): String = value.trim().lowercase()

    private companion object {
        const val MILLIS_PER_DAY = 86_400_000L
    }
}
