package com.music.bitchord.ai

import com.music.bitchord.audio.AudioOutputRoute
import com.music.bitchord.audio.SomiSoundProfile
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

class SomiAiSoundTuner(
    private val prefs: SomiAiPreferences,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
    }

    suspend fun tuneForTrack(
        trackTitle: String,
        artist: String,
        outputRoute: AudioOutputRoute,
        bpm: Float? = null,
        userAcousticGoal: String = "Maximum micro-detail, deep clean sub-bass, wide soundstage, zero harshness",
        languageCode: String = "en",
    ): Result<SomiSoundProfile> = withContext(Dispatchers.IO) {
        val key = prefs.apiKey
        if (key.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Add your free Gemini or Groq API key in SomiAI Settings first.")
            )
        }

        val languageName = if (languageCode == "de") "German" else "English"
        val systemPrompt = """
            You are a mastering-grade acoustic engineer inside SomiMusic.
            Design a subtle, audiophile 10-band EQ curve for maximum micro-detail, separation, and zero distortion.
            Bands (Hz): [32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000].
            Return ONLY valid JSON:
            {
              "name": "Short Profile Name",
              "description": "1-sentence acoustic explanation in $languageName",
              "gainsDb": [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0],
              "bypassAllDsp": false
            }
            Engineering constraints:
            - gainsDb MUST contain exactly 10 floats strictly between -6.0 and +6.0.
            - Keep 125-250 Hz clean (often slight cut -0.5 to -2.0 dB) so bass never masks fine details.
            - Avoid boosting 4000 Hz excessively (causes ear fatigue).
            - Use gentle boosts at 8000 Hz and 16000 Hz for micro-detail and air.
            - Never suggest clipping or extreme V-shape curves.
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("Track: $artist -$trackTitle")
            bpm?.let { appendLine("Detected BPM: ${it.toInt()}") }
            appendLine("Output Device: ${outputRoute.name}")
            appendLine("User Goal: $userAcousticGoal")
        }

        runCatching {
            val raw = when (prefs.provider) {
                AiProvider.GEMINI -> {
                    val primaryModel = prefs.activeModel()
                    runCatching {
                        requestGemini(key, primaryModel, systemPrompt, userPrompt)
                    }.getOrElse { primaryFailure ->
                        if (primaryModel == GEMINI_FALLBACK_MODEL) throw primaryFailure
                        requestGemini(key, GEMINI_FALLBACK_MODEL, systemPrompt, userPrompt)
                    }
                }
                AiProvider.GROQ -> requestGroq(key, prefs.activeModel(), systemPrompt, userPrompt)
            }
            val cleaned = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val parsed = json.decodeFromString<SomiSoundProfile>(cleaned)
            require(parsed.gainsDb.size == 10) { "AI returned invalid band count." }
            parsed.copy(gainsDb = parsed.gainsDb.map { it.coerceIn(-6f, 6f) })
        }
    }

    private suspend fun requestGemini(
        apiKey: String,
        model: String,
        systemInstruction: String,
        prompt: String,
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val response = http.post(url) {
            header("x-goog-api-key", apiKey)
            contentType(ContentType.Application.Json)
            setBody(
                GeminiReq(
                    systemInstruction = GeminiContent(listOf(GeminiPart(systemInstruction))),
                    contents = listOf(GeminiContent(listOf(GeminiPart(prompt)))),
                    generationConfig = GeminiConfig("application/json", 0.35),
                )
            )
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) error("Gemini error ${response.status.value}: $text")
        val root = json.parseToJsonElement(text).jsonObject
        return root["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("text")?.jsonPrimitive?.content
            ?: error("Empty Gemini response")
    }

    private suspend fun requestGroq(
        apiKey: String,
        model: String,
        systemInstruction: String,
        prompt: String,
    ): String {
        val url = "https://api.groq.com/openai/v1/chat/completions"
        val response = http.post(url) {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
            contentType(ContentType.Application.Json)
            setBody(
                GroqReq(
                    model = model,
                    messages = listOf(
                        GroqMsg("system", systemInstruction),
                        GroqMsg("user", prompt),
                    ),
                    responseFormat = GroqFmt("json_object"),
                    temperature = 0.35,
                )
            )
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) error("Groq error ${response.status.value}: $text")
        val root = json.parseToJsonElement(text).jsonObject
        return root["choices"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("message")?.jsonObject
            ?.get("content")?.jsonPrimitive?.content
            ?: error("Empty Groq response")
    }

    @Serializable
    private data class GeminiReq(
        val systemInstruction: GeminiContent,
        val contents: List<GeminiContent>,
        val generationConfig: GeminiConfig,
    )

    @Serializable
    private data class GeminiContent(val parts: List<GeminiPart>)

    @Serializable
    private data class GeminiPart(val text: String)

    @Serializable
    private data class GeminiConfig(val responseMimeType: String, val temperature: Double)

    @Serializable
    private data class GroqReq(
        val model: String,
        val messages: List<GroqMsg>,
        val responseFormat: GroqFmt,
        val temperature: Double,
    )

    @Serializable
    private data class GroqMsg(val role: String, val content: String)

    @Serializable
    private data class GroqFmt(val type: String)

    private companion object {
        const val GEMINI_FALLBACK_MODEL = "gemini-2.5-pro"
    }
}
