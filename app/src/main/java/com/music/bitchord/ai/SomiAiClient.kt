package com.music.bitchord.ai

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SomiAiClient(
    private val prefs: SomiAiPreferences,
    private val tasteStore: SomiTasteStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(json)
        }
    }

    suspend fun generateRecommendations(
        userPrompt: String? = null,
        seedTrack: String? = null,
        count: Int = 15,
        languageCode: String = "en",
    ): Result<AiPlaylistResponse> = withContext(Dispatchers.IO) {
        val key = prefs.apiKey
        if (key.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("API Key is empty. Add your free Gemini or Groq key in SomiAI Settings.")
            )
        }

        val tasteProfile = tasteStore.buildTasteSummary()
        val languageName = if (languageCode == "de") "German" else "English"
        val systemInstruction = """
            You are SomiAI, an expert audiophile DJ and music curator inside SomiMusic.
            Analyze the user's real listening behavior, skipped tracks, BPM flow, and time of day.
            Return ONLY valid JSON matching this exact schema:
            {
              "moodSummary": "one short DJ transition or vibe note, strictly in $languageName",
              "tracks": [
                {
                  "title": "Exact Track Name",
                  "artist": "Exact Artist Name",
                  "reason": "Brief reason in $languageName",
                  "targetBpm": 126,
                  "energy": "low|medium|high"
                }
              ]
            }
            Rules:
            - Recommend $count real, searchable tracks on YouTube Music.
            - Order tracks for smooth BPM & energy transitions (Automix-friendly).
            - Never repeat skipped tracks. Mix familiar vibes with high-quality discoveries.
            - Keep all explanatory text in $languageName; preserve original track and artist names.
        """.trimIndent()

        val prompt = buildString {
            appendLine("=== USER TASTE PROFILE ===")
            appendLine(tasteProfile)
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

        runCatching {
            val rawJson = when (prefs.provider) {
                AiProvider.GEMINI -> {
                    val primaryModel = prefs.activeModel()
                    runCatching {
                        callGemini(key, primaryModel, systemInstruction, prompt)
                    }.getOrElse { primaryFailure ->
                        if (primaryModel == GEMINI_FALLBACK_MODEL) throw primaryFailure
                        callGemini(key, GEMINI_FALLBACK_MODEL, systemInstruction, prompt)
                    }
                }
                AiProvider.GROQ -> callGroq(key, prefs.activeModel(), systemInstruction, prompt)
            }
            val cleaned = rawJson
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            json.decodeFromString<AiPlaylistResponse>(cleaned)
        }
    }

    private suspend fun callGemini(
        apiKey: String,
        model: String,
        systemInstruction: String,
        prompt: String,
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val body = GeminiRequest(
            systemInstruction = GeminiContent(parts = listOf(GeminiPart(systemInstruction))),
            contents = listOf(GeminiContent(parts = listOf(GeminiPart(prompt)))),
            generationConfig = GeminiGenerationConfig(
                responseMimeType = "application/json",
                temperature = 0.75,
            ),
        )

        val response = http.post(url) {
            header("x-goog-api-key", apiKey)
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            error("Gemini API error (${response.status.value}): $text")
        }

        val root = json.parseToJsonElement(text).jsonObject
        return root["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("text")?.jsonPrimitive?.content
            ?: error("Empty response from Gemini")
    }

    private suspend fun callGroq(
        apiKey: String,
        model: String,
        systemInstruction: String,
        prompt: String,
    ): String {
        val url = "https://api.groq.com/openai/v1/chat/completions"
        val body = GroqRequest(
            model = model,
            messages = listOf(
                GroqMessage(role = "system", content = systemInstruction),
                GroqMessage(role = "user", content = prompt),
            ),
            responseFormat = GroqResponseFormat(type = "json_object"),
            temperature = 0.75,
        )

        val response = http.post(url) {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            error("Groq API error (${response.status.value}): $text")
        }

        val root = json.parseToJsonElement(text).jsonObject
        return root["choices"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("message")?.jsonObject
            ?.get("content")?.jsonPrimitive?.content
            ?: error("Empty response from Groq")
    }

    @Serializable
    private data class GeminiRequest(
        val systemInstruction: GeminiContent,
        val contents: List<GeminiContent>,
        val generationConfig: GeminiGenerationConfig,
    )

    @Serializable
    private data class GeminiContent(val parts: List<GeminiPart>)

    @Serializable
    private data class GeminiPart(val text: String)

    @Serializable
    private data class GeminiGenerationConfig(
        val responseMimeType: String,
        val temperature: Double,
    )

    @Serializable
    private data class GroqRequest(
        val model: String,
        val messages: List<GroqMessage>,
        val responseFormat: GroqResponseFormat,
        val temperature: Double,
    )

    @Serializable
    private data class GroqMessage(val role: String, val content: String)

    @Serializable
    private data class GroqResponseFormat(val type: String)

    private companion object {
        const val GEMINI_FALLBACK_MODEL = "gemini-2.5-pro"
    }
}
