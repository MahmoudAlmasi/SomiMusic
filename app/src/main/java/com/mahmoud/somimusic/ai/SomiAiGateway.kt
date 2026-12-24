package com.mahmoud.somimusic.ai

import com.mahmoud.somimusic.data.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Asks a cloud model for one JSON object. The one place the app talks to them. */
internal class SomiAiGateway(
    transport: OkHttpClient = Http.transportClient,
    private val geminiUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    private val groqUrl: String = "https://api.groq.com/openai/v1",
) {
    /** A model may think for most of a minute before its first byte. */
    private val client by lazy {
        transport.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(75, TimeUnit.SECONDS)
            .build()
    }

    /**
     * The model's answer to [prompt], as the text of a JSON object.
     *
     * Goes on to the next model only when another model could do better: one
     * that was retired, is overloaded or has used up its free requests. A key
     * nobody accepts, or no network, ends it at once.
     */
    suspend fun askForJson(settings: SomiAiSettings, system: String, prompt: String): String {
        val key = settings.keyFor(settings.provider)
        if (key.isEmpty()) throw AiException(AiFailure.MISSING_KEY, "No API key for ${settings.provider.displayName}")
        var failed: AiException? = null
        for (model in settings.modelsToTry()) {
            try {
                return when (settings.provider) {
                    AiProvider.GEMINI -> askGemini(key, model, system, prompt)
                    AiProvider.GROQ -> askGroq(key, model, system, prompt)
                }
            } catch (e: AiException) {
                if (e.failure != AiFailure.SERVICE && e.failure != AiFailure.RATE_LIMITED) throw e
                failed = failed ?: e
            }
        }
        throw checkNotNull(failed)
    }

    private suspend fun askGemini(key: String, model: String, system: String, prompt: String): String {
        val body = buildJsonObject {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { addJsonObject { put("text", system) } }
            }
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") { addJsonObject { put("text", prompt) } }
                }
            }
            putJsonObject("generationConfig") { put("responseMimeType", "application/json") }
        }
        // Google writes its names "models/gemini-…" in places; either form will do.
        val url = "$geminiUrl/models/${model.removePrefix("models/")}:generateContent"
        val reply = send(url, "x-goog-api-key" to key, body)
        val parts = reply["candidates"][0]["content"]["parts"] as? JsonArray
        return jsonObjectIn(
            parts.orEmpty()
                .filter { (it["thought"] as? JsonPrimitive)?.booleanOrNull != true }
                .joinToString("") { it["text"].text().orEmpty() },
        )
    }

    private suspend fun askGroq(key: String, model: String, system: String, prompt: String): String {
        val body = buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", system) }
                addJsonObject { put("role", "user"); put("content", prompt) }
            }
            putJsonObject("response_format") { put("type", "json_object") }
        }
        val reply = send("$groqUrl/chat/completions", "Authorization" to "Bearer $key", body)
        return jsonObjectIn(reply["choices"][0]["message"]["content"].text().orEmpty())
    }

    private suspend fun send(url: String, credential: Pair<String, String>, body: JsonObject): JsonElement {
        val (status, text) = try {
            val request = Request.Builder()
                .url(url)
                .header(credential.first, credential.second)
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()
            withContext(Dispatchers.IO) {
                client.newCall(request).await().use { it.code to it.body.string() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: IOException) {
            throw AiException(AiFailure.OFFLINE, "The AI service could not be reached", e)
        } catch (e: IllegalArgumentException) {
            // A key or a model name with characters no header or address may hold.
            throw AiException(AiFailure.INVALID_KEY, "The API key or model name is not valid", e)
        }
        if (status !in 200..299) throw AiException(failureFor(status, text), "The AI service answered HTTP $status")
        return runCatching { Json.parseToJsonElement(text) }.getOrNull()
            ?: throw AiException(AiFailure.SERVICE, "The AI service answered something other than JSON")
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        /** Google answers a bad key with a 400, which otherwise means a bad request. */
        internal fun failureFor(status: Int, body: String): AiFailure = when {
            status == 401 || status == 403 -> AiFailure.INVALID_KEY
            status == 400 && ("API_KEY_INVALID" in body || "API key not valid" in body) -> AiFailure.INVALID_KEY
            status == 429 -> AiFailure.RATE_LIMITED
            else -> AiFailure.SERVICE
        }

        /** The object in [text], without the code fence or the remark some models wrap it in. */
        internal fun jsonObjectIn(text: String): String {
            val from = text.indexOf('{')
            val to = text.lastIndexOf('}')
            if (from < 0 || to < from) throw AiException(AiFailure.SERVICE, "The model's answer held no JSON object")
            return text.substring(from, to + 1)
        }
    }
}

// Reading a reply that may be missing any step of the way down to its text.
private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
private operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)
private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }

        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
    })
}
