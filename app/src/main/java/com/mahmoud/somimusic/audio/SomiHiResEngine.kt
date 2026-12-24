package com.mahmoud.somimusic.audio

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.RequiresApi
import com.mahmoud.somimusic.data.DebugLog
import com.mahmoud.somimusic.playback.AudioRouting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.sqrt

enum class AudioOutputRoute {
    USB_DAC,
    WIRED_HEADPHONES,
    BLUETOOTH_AUDIO,
    SPEAKER,
}

@Serializable
data class SomiSoundProfile(
    val name: String,
    val description: String = "",
    /** One gain per band of [SomiAudioPresets.BAND_CENTERS]. */
    val gainsDb: List<Float>,
    val bypassAllDsp: Boolean = false,
) {
    /**
     * How far everything is turned down first, so that the loudest boost still
     * peaks below full scale and the limiter is left with nothing to do.
     */
    val preampDb: Float
        get() {
            val loudest = if (bypassAllDsp) 0f else gainsDb.maxOrNull() ?: 0f
            return if (loudest > 0f) -(loudest + PREAMP_HEADROOM_DB) else 0f
        }
}

private const val PREAMP_HEADROOM_DB = 0.8f

object SomiAudioPresets {
    /** The middle of each band in Hz, which is what the studio labels them with. */
    val BAND_CENTERS = floatArrayOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

    /**
     * The top of each band in Hz, halfway to the next centre by ear.
     *
     * [DynamicsProcessing] is given a band's upper edge and starts the next one
     * there. Handed the centres instead, every gain landed half an octave low:
     * the "16 kHz" slider worked on 8 to 16 kHz and the air above it on nothing.
     */
    val BAND_EDGES = FloatArray(BAND_CENTERS.size) { band ->
        if (band < BAND_CENTERS.lastIndex) sqrt(BAND_CENTERS[band] * BAND_CENTERS[band + 1]) else 20_000f
    }

    val PURE_BIT_PERFECT = SomiSoundProfile(
        name = "Pure Bit-Perfect",
        gainsDb = List(BAND_CENTERS.size) { 0f },
        bypassAllDsp = true,
    )

    val MICRO_DETAIL_REFERENCE = SomiSoundProfile(
        name = "Micro-Detail Reference",
        gainsDb = listOf(
            1.5f,  // 32 Hz: deep sub-bass extension
            0.5f,  // 64 Hz: tight punch
            -1.0f, // 125 Hz: remove muddiness
            -0.5f, // 250 Hz: open lower-mids
            0.0f,  // 500 Hz: neutral body
            0.5f,  // 1 kHz: natural presence
            1.0f,  // 2 kHz: vocal & transient definition
            -0.5f, // 4 kHz: prevent ear fatigue
            2.2f,  // 8 kHz: crisp micro-detail & hi-hats
            3.0f,  // 16 kHz: airy soundstage & harmonics
        ),
    )

    val SUB_BASS_AND_AIR = SomiSoundProfile(
        name = "Sub-Bass & Air",
        gainsDb = listOf(
            3.5f,  // 32 Hz: deep sub-bass rumble
            2.0f,  // 64 Hz: clean kick punch
            -1.5f, // 125 Hz: carve mud so bass stays tight
            -1.0f, // 250 Hz: separation
            0.0f,  // 500 Hz
            0.5f,  // 1 kHz
            1.2f,  // 2 kHz: crisp vocals
            0.0f,  // 4 kHz
            2.0f,  // 8 kHz: fine percussion detail
            2.8f,  // 16 kHz: spacious air
        ),
    )

    val ALL = listOf(MICRO_DETAIL_REFERENCE, SUB_BASS_AND_AIR, PURE_BIT_PERFECT)
}

/** Whether the studio's equalizer is really in the signal path. */
enum class DspState {
    /** Nothing has played yet, so there is no audio session to attach to. */
    WAITING,
    ACTIVE,

    /** Taken out of the path by a profile that asks for no processing. */
    BYPASSED,

    /** Android 8, or a device that ships without the effect. */
    UNSUPPORTED,
}

/**
 * One [DynamicsProcessing] effect on the player's audio session.
 *
 * An effect lives in the system's audio server, which can refuse it, take its
 * control away or restart under it, and answers each of those with an
 * exception. None of them may reach the playback service: music without the
 * equalizer is a disappointment, a crashed player is a bug.
 */
private class SomiHiResEngine {
    private var effect: DynamicsProcessing? = null
    private var sessionId = 0

    fun attach(sessionId: Int, profile: SomiSoundProfile): DspState {
        if (sessionId != this.sessionId) release()
        this.sessionId = sessionId
        return apply(profile)
    }

    fun apply(profile: SomiSoundProfile): DspState {
        if (sessionId <= 0) return DspState.WAITING
        if (profile.bypassAllDsp || profile.gainsDb.size != SomiAudioPresets.BAND_CENTERS.size) {
            // Removed rather than disabled: a disabled effect still sits in the path.
            releaseEffect()
            return DspState.BYPASSED
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return DspState.UNSUPPORTED
        // An effect that stopped answering is replaced once before giving up on it.
        return if (tryApply(profile) || tryApply(profile)) DspState.ACTIVE else DspState.UNSUPPORTED
    }

    fun release() {
        releaseEffect()
        sessionId = 0
    }

    private fun releaseEffect() {
        runCatching { effect?.release() }
        effect = null
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun tryApply(profile: SomiSoundProfile): Boolean = runCatching {
        val dp = effect ?: DynamicsProcessing(0, sessionId, config()).also { effect = it }
        val eq = DynamicsProcessing.Eq(true, true, SomiAudioPresets.BAND_EDGES.size)
        SomiAudioPresets.BAND_EDGES.forEachIndexed { band, edge ->
            eq.setBand(band, DynamicsProcessing.EqBand(true, edge, profile.gainsDb[band].coerceIn(-8f, 8f)))
        }
        dp.setInputGainAllChannelsTo(profile.preampDb)
        dp.setPreEqAllChannelsTo(eq)
        dp.setLimiterAllChannelsTo(
            DynamicsProcessing.Limiter(
                true,   // in use
                true,   // enabled
                0,      // link group: both channels move together
                1.0f,   // attack, ms
                60.0f,  // release, ms
                10.0f,  // ratio
                -0.3f,  // threshold, dB
                0.0f,   // post gain, dB
            ),
        )
        dp.enabled = true
    }.onFailure {
        DebugLog.w("SomiHiRes", "equalizer unavailable on session $sessionId: ${it.message}")
        releaseEffect()
    }.isSuccess

    @RequiresApi(Build.VERSION_CODES.P)
    private fun config(): DynamicsProcessing.Config = DynamicsProcessing.Config.Builder(
        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
        2,      // channels
        true,   // pre-EQ, which is the equalizer
        SomiAudioPresets.BAND_EDGES.size,
        false,  // no multiband compressor: dynamics are left alone
        0,
        false,  // no post-EQ
        0,
        true,   // limiter
    ).setPreferredFrameDuration(FRAME_MS).build()

    private companion object {
        /**
         * How much audio the effect transforms at a time, and so how finely it
         * can tell frequencies apart. Its default of 10 ms resolves about 94 Hz,
         * which leaves the 32, 64 and 125 Hz bands with nothing of their own to
         * act on; 40 ms resolves about 23 Hz.
         */
        const val FRAME_MS = 40f
    }
}

/** The studio's sound profile: chosen on its screen, kept on disk, applied to the player's session. */
object SomiAudioBridge {
    private const val PREFS_NAME = "somi_audio_profile_prefs"
    private const val KEY_PROFILE = "active_profile_json"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val engine = SomiHiResEngine()
    private var restored = false

    private val _profile = MutableStateFlow(SomiAudioPresets.MICRO_DETAIL_REFERENCE)
    val profile: StateFlow<SomiSoundProfile> = _profile.asStateFlow()

    private val _state = MutableStateFlow(DspState.WAITING)
    val state: StateFlow<DspState> = _state.asStateFlow()

    /** Reads the saved profile once, for whichever of the screen and the service asks first. */
    @Synchronized
    fun init(context: Context) {
        if (restored) return
        restored = true
        prefs(context).getString(KEY_PROFILE, null)
            ?.let { runCatching { json.decodeFromString<SomiSoundProfile>(it) }.getOrNull() }
            ?.takeIf { it.gainsDb.size == SomiAudioPresets.BAND_CENTERS.size }
            ?.let { _profile.value = it }
    }

    @Synchronized
    fun onAudioSessionId(context: Context, audioSessionId: Int) {
        if (audioSessionId <= 0) return
        init(context)
        _state.value = engine.attach(audioSessionId, _profile.value)
    }

    @Synchronized
    fun applyProfile(context: Context, newProfile: SomiSoundProfile) {
        init(context)
        _profile.value = newProfile
        _state.value = engine.apply(newProfile)
        prefs(context).edit().putString(KEY_PROFILE, json.encodeToString(newProfile)).apply()
    }

    @Synchronized
    fun release() {
        engine.release()
        _state.value = DspState.WAITING
    }

    /** Where the music is going right now, by the same reckoning as the output picker. */
    fun outputRoute(context: Context): AudioOutputRoute {
        val manager = context.getSystemService(AudioManager::class.java)
        val outputs = runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return AudioOutputRoute.SPEAKER
        val active = AudioRouting.activeOf(outputs, AudioRouting.selectedId.value)
        return when (active?.let { AudioRouting.kindOf(it.type) }) {
            AudioRouting.Kind.USB -> AudioOutputRoute.USB_DAC
            AudioRouting.Kind.WIRED -> AudioOutputRoute.WIRED_HEADPHONES
            AudioRouting.Kind.BLUETOOTH -> AudioOutputRoute.BLUETOOTH_AUDIO
            else -> AudioOutputRoute.SPEAKER
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
