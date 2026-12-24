package com.mahmoud.somimusic

import com.mahmoud.somimusic.ai.AiProvider
import com.mahmoud.somimusic.ai.SomiAiSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SomiAiSettingsTest {

    @Test
    fun `each provider keeps its own key and model`() {
        val settings = SomiAiSettings()
            .with(AiProvider.GEMINI, " gemini-key ", "gemini-custom")
            .with(AiProvider.GROQ, "groq-key", "")

        assertEquals(AiProvider.GROQ, settings.provider)
        assertEquals("groq-key", settings.keyFor(AiProvider.GROQ))
        assertEquals("gemini-key", settings.keyFor(AiProvider.GEMINI))
        // Google's model must not follow the listener over to Groq.
        assertEquals(AiProvider.GROQ.models, settings.modelsToTry())
        assertEquals("gemini-custom", settings.modelFor(AiProvider.GEMINI))
    }

    @Test
    fun `the listener's own model is asked first and only once`() {
        val own = SomiAiSettings().with(AiProvider.GEMINI, "key", AiProvider.GEMINI.models.last())
        assertEquals(AiProvider.GEMINI.models.reversed(), own.modelsToTry())
        assertEquals("mine", SomiAiSettings().with(AiProvider.GEMINI, "key", "mine").modelsToTry().first())
    }

    @Test
    fun `a blank key is no key`() {
        assertFalse(SomiAiSettings().hasKey)
        assertFalse(SomiAiSettings().with(AiProvider.GROQ, "   ", "").hasKey)
        assertTrue(SomiAiSettings().with(AiProvider.GROQ, "k", "").hasKey)
    }

    @Test
    fun `keys stay out of anything that prints the settings`() {
        assertFalse("secret" in SomiAiSettings().with(AiProvider.GROQ, "secret", "").toString())
    }
}
