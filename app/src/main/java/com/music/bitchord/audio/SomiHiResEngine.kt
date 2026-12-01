package com.music.bitchord.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    // 10-band audiophile frequencies: 32, 64, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz
    val gainsDb: List<Float>,
    val bypassAllDsp: Boolean = false,
)

object SomiAudioPresets {
    val BAND_FREQUENCIES = floatArrayOf(
        32f, 64f, 125f, 250f, 500f,
        1000f, 2000f, 4000f, 8000f, 16000f,
    )

    val PURE_BIT_PERFECT = SomiSoundProfile(
        name = "Pure Bit-Perfect",
        description = "خروجی خام بدون هیچ پردازش اضافه (ایده‌آل برای DAC اکسترنال)",
        gainsDb = List(10) { 0f },
        bypassAllDsp = true,
    )

    val MICRO_DETAIL_REFERENCE = SomiSoundProfile(
        name = "Micro-Detail Reference",
        description = "حداکثر جزئیات ریز، تفکیک سازها و هوای بالا بدون تیزی آزاردهنده",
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
        bypassAllDsp = false,
    )

    val SUB_BASS_AND_AIR = SomiSoundProfile(
        name = "Sub-Bass & Air",
        description = "ساب‌بیس عمیق و کوبنده همراه با تفکیک بالای وکال و جزئیات ریز",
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
        bypassAllDsp = false,
    )

    val ALL = listOf(MICRO_DETAIL_REFERENCE, SUB_BASS_AND_AIR, PURE_BIT_PERFECT)
}

class SomiHiResEngine(private val context: Context) {
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var currentSessionId: Int = 0
    var activeProfile: SomiSoundProfile = SomiAudioPresets.MICRO_DETAIL_REFERENCE
        private set

    val isDspAttached: Boolean
        get() = dynamicsProcessing != null && currentSessionId > 0

    @OptIn(UnstableApi::class)
    fun createAudiophileAudioSink(): DefaultAudioSink {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(true)
            .build()
    }

    fun detectOutputRoute(): AudioOutputRoute {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return AudioOutputRoute.SPEAKER
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val hasUsb = devices.any {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (hasUsb) return AudioOutputRoute.USB_DAC

        val hasWired = devices.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
        if (hasWired) return AudioOutputRoute.WIRED_HEADPHONES

        val hasBluetooth = devices.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        if (hasBluetooth) return AudioOutputRoute.BLUETOOTH_AUDIO

        return AudioOutputRoute.SPEAKER
    }

    fun attachToAudioSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (currentSessionId == audioSessionId && dynamicsProcessing != null) {
            applyProfile(activeProfile)
            return
        }
        release()
        currentSessionId = audioSessionId
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            initDynamicsProcessing(audioSessionId)
            applyProfile(activeProfile)
        }
    }

    fun calculateSafePreampDb(profile: SomiSoundProfile): Float {
        if (profile.bypassAllDsp) return 0f
        val maxBoost = profile.gainsDb.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        return if (maxBoost > 0f) -(maxBoost + 0.8f) else 0f
    }

    fun applyProfile(profile: SomiSoundProfile) {
        activeProfile = profile
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val dp = dynamicsProcessing ?: return

        if (profile.bypassAllDsp || profile.gainsDb.size != SomiAudioPresets.BAND_FREQUENCIES.size) {
            dp.enabled = false
            return
        }

        dp.setInputGainAllChannelsTo(calculateSafePreampDb(profile))

        val eq = DynamicsProcessing.Eq(true, true, SomiAudioPresets.BAND_FREQUENCIES.size)
        SomiAudioPresets.BAND_FREQUENCIES.forEachIndexed { index, freq ->
            val clampedGain = profile.gainsDb[index].coerceIn(-8f, 8f)
            eq.setBand(index, DynamicsProcessing.EqBand(true, freq, clampedGain))
        }
        dp.setPreEqAllChannelsTo(eq)

        val limiter = DynamicsProcessing.Limiter(
            true,   // inUse
            true,   // enabled
            0,      // stereo linked
            1.0f,   // attackTime ms
            60.0f,  // releaseTime ms
            10.0f,  // ratio
            -0.3f,  // threshold dB (true-peak safe)
            0.0f,   // postGain dB
        )
        dp.setLimiterAllChannelsTo(limiter)
        dp.enabled = true
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun initDynamicsProcessing(audioSessionId: Int) {
        runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true,
                SomiAudioPresets.BAND_FREQUENCIES.size,
                false, // No multiband compressor -> full micro-dynamics preserved
                0,
                false,
                0,
                true,  // Transparent limiter ON
            ).build()
            dynamicsProcessing = DynamicsProcessing(0, audioSessionId, config)
        }
    }

    fun release() {
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
        currentSessionId = 0
    }
}

/**
 * Process-wide bridge connecting PlaybackService's ExoPlayer session with SomiAI Studio UI.
 */
object SomiAudioBridge {
    private const val PREFS_NAME = "somi_audio_profile_prefs"
    private const val KEY_PROFILE = "active_profile_json"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var engine: SomiHiResEngine? = null

    private val _profile = MutableStateFlow(SomiAudioPresets.MICRO_DETAIL_REFERENCE)
    val profile: StateFlow<SomiSoundProfile> = _profile.asStateFlow()

    private val _sessionId = MutableStateFlow(0)
    val sessionId: StateFlow<Int> = _sessionId.asStateFlow()

    @Synchronized
    fun init(context: Context): SomiHiResEngine {
        val appCtx = context.applicationContext
        engine?.let { return it }
        val created = SomiHiResEngine(appCtx)
        val saved = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE, null)
            ?.let { runCatching { json.decodeFromString<SomiSoundProfile>(it) }.getOrNull() }
            ?.takeIf { it.gainsDb.size == SomiAudioPresets.BAND_FREQUENCIES.size }
        val initial = saved ?: SomiAudioPresets.MICRO_DETAIL_REFERENCE
        _profile.value = initial
        created.applyProfile(initial)
        engine = created
        return created
    }

    @Synchronized
    fun onAudioSessionId(context: Context, audioSessionId: Int) {
        if (audioSessionId <= 0) return
        val eng = init(context)
        _sessionId.value = audioSessionId
        eng.attachToAudioSession(audioSessionId)
        eng.applyProfile(_profile.value)
    }

    @Synchronized
    fun applyProfile(context: Context, newProfile: SomiSoundProfile) {
        val appCtx = context.applicationContext
        val eng = init(appCtx)
        _profile.value = newProfile
        eng.applyProfile(newProfile)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE, json.encodeToString(newProfile))
            .apply()
    }

    fun detectOutputRoute(context: Context): AudioOutputRoute = init(context).detectOutputRoute()

    fun preampDb(profile: SomiSoundProfile): Float {
        if (profile.bypassAllDsp) return 0f
        val maxBoost = profile.gainsDb.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        return if (maxBoost > 0f) -(maxBoost + 0.8f) else 0f
    }

    @Synchronized
    fun release() {
        engine?.release()
        _sessionId.value = 0
    }
}
