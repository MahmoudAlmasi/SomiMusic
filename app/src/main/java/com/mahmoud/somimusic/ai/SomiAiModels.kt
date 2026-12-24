package com.mahmoud.somimusic.ai

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/**
 * The cloud services SomiAI can use, each with the listener's own key.
 *
 * Two models apiece, tried in order. Both services retire models a few times a
 * year and this app has no store to push an update through, so the first is an
 * alias or a flagship that outlives versions and the second is there for the
 * day the first is gone, or out of free requests.
 */
enum class AiProvider(val displayName: String, internal val models: List<String>) {
    /** Free keys at https://aistudio.google.com/apikey */
    GEMINI("Google Gemini", listOf("gemini-flash-latest", "gemini-3.5-flash-lite")),

    /** Free keys at https://console.groq.com/keys */
    GROQ("Groq", listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b")),
}

@Serializable
data class AiTrackRecommendation(
    val title: String,
    val artist: String,
    val reason: String = "",
    /** A Float because models answer 126, 126.0 and "126" alike. */
    val targetBpm: Float? = null,
)

@Serializable
data class AiPlaylistResponse(
    val moodSummary: String = "",
    val tracks: List<AiTrackRecommendation> = emptyList(),
)

/** Why a cloud request came to nothing, in the terms the studio explains it in. */
enum class AiFailure { MISSING_KEY, INVALID_KEY, RATE_LIMITED, OFFLINE, SERVICE }

class AiException(
    val failure: AiFailure,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** [runCatching] for suspending work: closing the studio mid-request is not a failed request. */
internal inline fun <T> aiResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (e: Exception) {
    Result.failure(e)
}
