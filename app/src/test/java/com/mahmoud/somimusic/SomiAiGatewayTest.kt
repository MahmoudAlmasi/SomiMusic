package com.mahmoud.somimusic

import com.mahmoud.somimusic.ai.AiException
import com.mahmoud.somimusic.ai.AiFailure
import com.mahmoud.somimusic.ai.AiProvider
import com.mahmoud.somimusic.ai.SomiAiGateway
import com.mahmoud.somimusic.ai.SomiAiSettings
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** What goes out to the two cloud services, and what is made of what comes back. */
class SomiAiGatewayTest {

    private val server = MockWebServer()
    private val gemini = SomiAiSettings().with(AiProvider.GEMINI, "g-key", "")
    private val groq = SomiAiSettings().with(AiProvider.GROQ, "q-key", "")

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun ask(settings: SomiAiSettings, base: String = server.url("/v1").toString()) = runBlocking {
        SomiAiGateway(OkHttpClient(), geminiUrl = base, groqUrl = base).askForJson(settings, "be brief", "a wish")
    }

    private fun failure(settings: SomiAiSettings, base: String = server.url("/v1").toString()) =
        assertThrows(AiException::class.java) { ask(settings, base) }.failure

    private fun groqReply(content: String) =
        MockResponse().setBody("""{"choices":[{"message":{"content":${Json.encodeToString(content)}}}]}""")

    @Test
    fun `groq is asked for JSON in the words its API knows`() {
        server.enqueue(groqReply("""{"a":1}"""))
        assertEquals("""{"a":1}""", ask(groq))

        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer q-key", request.getHeader("Authorization"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(AiProvider.GROQ.models.first(), body.getValue("model").jsonPrimitive.content)
        assertEquals("json_object", body.getValue("response_format").jsonObject.getValue("type").jsonPrimitive.content)
        assertNull(body["responseFormat"])
    }

    @Test
    fun `gemini's key travels in a header and its thoughts are left out`() {
        server.enqueue(
            MockResponse().setBody(
                """{"candidates":[{"content":{"parts":[{"text":"{ hmm }","thought":true},""" +
                    """{"text":"{\"a\":"},{"text":"1}"}]}}]}""",
            ),
        )
        assertEquals("""{"a":1}""", ask(gemini))

        val request = server.takeRequest()
        assertEquals("/v1/models/${AiProvider.GEMINI.models.first()}:generateContent", request.path)
        assertEquals("g-key", request.getHeader("x-goog-api-key"))
    }

    @Test
    fun `a retired or exhausted model makes way for the next`() {
        for (status in listOf(404, 429, 503)) {
            server.enqueue(MockResponse().setResponseCode(status))
            server.enqueue(groqReply("{}"))
            assertEquals("{}", ask(groq))
            server.takeRequest()
            val second = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertEquals(AiProvider.GROQ.models.last(), second.getValue("model").jsonPrimitive.content)
        }
    }

    @Test
    fun `with every model down the first reason is the one given`() {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(AiFailure.RATE_LIMITED, failure(groq))
    }

    @Test
    fun `a rejected key is not tried on every model`() {
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(AiFailure.INVALID_KEY, failure(groq))
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"API key not valid."}}"""))
        assertEquals(AiFailure.INVALID_KEY, failure(gemini))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `the other ways to fail each have their own name`() {
        assertEquals(AiFailure.MISSING_KEY, failure(SomiAiSettings()))
        // A pasted key with a line break in it cannot even be sent.
        assertEquals(AiFailure.INVALID_KEY, failure(SomiAiSettings().with(AiProvider.GROQ, "a\nb", "")))
        val gone = server.url("/v1").toString()
        server.shutdown()
        assertEquals(AiFailure.OFFLINE, failure(groq, gone))
    }

    @Test
    fun `an answer wrapped in talk is unwrapped and one without an object is not guessed at`() {
        assertEquals("""{"a":{}}""", SomiAiGateway.jsonObjectIn("Sure!\n```json\n{\"a\":{}}\n```"))
        assertThrows(AiException::class.java) { SomiAiGateway.jsonObjectIn("I would rather not") }
    }
}
