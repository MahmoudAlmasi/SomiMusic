package com.mahmoud.somimusic

import com.mahmoud.somimusic.auth.AccessClient
import com.mahmoud.somimusic.auth.AccessFailure
import com.mahmoud.somimusic.auth.AccessVerdict
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class AccessClientTest {

    private val server = MockWebServer()

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun ask(baseUrl: String = server.url("/").toString()) = runBlocking {
        AccessClient(baseUrl, OkHttpClient()).verify("somi", "p\"ss", "ab12")
    }

    @Test
    fun `asks for the account by name, password and device`() {
        server.enqueue(MockResponse().setBody("""{"valid":true,"expiresAt":20,"reason":"ok","serverTime":10}"""))

        assertEquals(AccessVerdict.Granted(expiresAt = 20L, serverTime = 10L), ask())

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/verify", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("somi", body.getValue("username").jsonPrimitive.content)
        assertEquals("p\"ss", body.getValue("password").jsonPrimitive.content)
        assertEquals("ab12", body.getValue("deviceId").jsonPrimitive.content)
    }

    @Test
    fun `reads the reason out of an error status`() {
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"valid":false,"expiresAt":null,"reason":"device_mismatch","serverTime":10}"""),
        )
        assertEquals(AccessVerdict.Refused(AccessFailure.DEVICE_MISMATCH), ask())
    }

    @Test
    fun `an unreachable service is not a refusal`() {
        val gone = server.url("/").toString()
        server.shutdown()
        assertEquals(AccessVerdict.NoAnswer(AccessFailure.OFFLINE), ask(gone))
    }

    @Test
    fun `an address that is none is a service failure, not a crash`() {
        assertEquals(AccessVerdict.NoAnswer(AccessFailure.SERVICE), ask("not a url"))
    }
}
