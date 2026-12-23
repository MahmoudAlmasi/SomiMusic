package com.mahmoud.somimusic.ai

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Reads what a model wrote: right in outline, careless in the details. */
internal val ModelJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

/** The language SomiAI writes its notes in, by the app's own language code. */
internal fun aiLanguageName(languageCode: String): String = when (languageCode) {
    "de" -> "German"
    "fa" -> "Persian"
    else -> "English"
}

/** The cloud half of the AI DJ: tracks picked for this listener, and a line about why. */
internal class SomiAiClient(
    private val tasteStore: SomiTasteStore,
    private val gateway: SomiAiGateway = SomiAiGateway(),
) {
    suspend fun generateRecommendations(
        settings: SomiAiSettings,
        userPrompt: String? = null,
        seedTrack: String? = null,
        count: Int = 15,
        languageCode: String = "en",
    ): Result<AiPlaylistResponse> = aiResult {
        val language = aiLanguageName(languageCode)
        val system = """
            You are SomiAI, an expert audiophile DJ and music curator inside SomiMusic.
            Analyze the user's real listening behavior, skipped tracks, BPM flow, and time of day.
            Return ONLY valid JSON matching this exact schema:
            {
              "moodSummary": "one short DJ transition or vibe note, strictly in $language",
              "tracks": [
                {
                  "title": "Exact Track Name",
                  "artist": "Exact Artist Name",
                  "reason": "Brief reason in $language",
                  "targetBpm": 126
                }
              ]
            }
            Rules:
            - Recommend $count real, searchable tracks on YouTube Music.
            - Order tracks for smooth BPM & energy transitions (Automix-friendly).
            - Never repeat skipped tracks. Mix familiar vibes with high-quality discoveries.
            - Keep all explanatory text in $language; preserve original track and artist names.
        """.trimIndent()
        val prompt = buildString {
            appendLine("=== USER TASTE PROFILE ===")
            appendLine(tasteStore.profile().summary())
            if (!seedTrack.isNullOrBlank()) {
                appendLine("=== CURRENTLY PLAYING SEED ===")
                appendLine(seedTrack)
            }
            if (!userPrompt.isNullOrBlank()) {
                appendLine("=== USER REQUEST ===")
                appendLine(userPrompt)
            } else {
                appendLine("=== TASK ===")
                appendLine("Generate a seamless Smart Queue tailored to the user's taste and current time of day.")
            }
        }
        val answer = gateway.askForJson(settings, system, prompt)
        try {
            ModelJson.decodeFromString<AiPlaylistResponse>(answer)
        } catch (e: SerializationException) {
            throw AiException(AiFailure.SERVICE, "The model's playlist could not be read", e)
        }
    }
}
