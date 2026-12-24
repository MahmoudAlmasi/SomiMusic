package com.mahmoud.somimusic.ai

import com.mahmoud.somimusic.audio.AudioOutputRoute
import com.mahmoud.somimusic.audio.SomiAudioPresets
import com.mahmoud.somimusic.audio.SomiSoundProfile
import kotlinx.serialization.SerializationException

/** The cloud half of the Hi-Res tab: an EQ curve drawn up for one track on one output. */
internal class SomiAiSoundTuner(
    private val gateway: SomiAiGateway = SomiAiGateway(),
) {
    suspend fun tuneForTrack(
        settings: SomiAiSettings,
        trackTitle: String,
        artist: String,
        outputRoute: AudioOutputRoute,
        goal: String,
        languageCode: String = "en",
    ): Result<SomiSoundProfile> = aiResult {
        val language = aiLanguageName(languageCode)
        val system = """
            You are a mastering-grade acoustic engineer inside SomiMusic.
            Design a subtle, audiophile 10-band EQ curve for maximum micro-detail, separation, and zero distortion.
            Bands (Hz): [32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000].
            Return ONLY valid JSON:
            {
              "name": "Short Profile Name",
              "description": "1-sentence acoustic explanation in $language",
              "gainsDb": [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0]
            }
            Engineering constraints:
            - gainsDb MUST contain exactly 10 floats strictly between -6.0 and +6.0.
            - Keep 125-250 Hz clean (often slight cut -0.5 to -2.0 dB) so bass never masks fine details.
            - Avoid boosting 4000 Hz excessively (causes ear fatigue).
            - Use gentle boosts at 8000 Hz and 16000 Hz for micro-detail and air.
            - Never suggest clipping or extreme V-shape curves.
        """.trimIndent()
        val prompt = """
            Track: $artist - $trackTitle
            Output Device: ${outputRoute.name}
            User Goal: $goal
        """.trimIndent()
        readProfile(gateway.askForJson(settings, system, prompt))
    }

    companion object {
        /** A curve is only worth applying whole: ten finite gains, held to a gentle range. */
        internal fun readProfile(answer: String): SomiSoundProfile {
            val profile = try {
                ModelJson.decodeFromString<SomiSoundProfile>(answer)
            } catch (e: SerializationException) {
                throw AiException(AiFailure.SERVICE, "The model's sound profile could not be read", e)
            }
            if (profile.gainsDb.size != SomiAudioPresets.BAND_CENTERS.size || profile.gainsDb.any { !it.isFinite() }) {
                throw AiException(AiFailure.SERVICE, "The model's sound profile has the wrong bands")
            }
            return profile.copy(
                name = profile.name.trim().ifEmpty { "SomiAI" }.take(MAX_NAME),
                gainsDb = profile.gainsDb.map { it.coerceIn(-6f, 6f) },
                bypassAllDsp = false,
            )
        }

        private const val MAX_NAME = 40
    }
}
