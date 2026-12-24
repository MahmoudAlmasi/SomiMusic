package com.mahmoud.somimusic

import android.content.ComponentName
import android.media.audiofx.AudioEffect
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.mahmoud.somimusic.audio.DspState
import com.mahmoud.somimusic.audio.SomiAudioBridge
import com.mahmoud.somimusic.auth.AccessGate
import com.mahmoud.somimusic.auth.AccessGateStatus
import com.mahmoud.somimusic.auth.AccessSessionStore
import com.mahmoud.somimusic.auth.AccessVerdict
import com.mahmoud.somimusic.data.model.Song
import com.mahmoud.somimusic.data.settings.AppSettings
import com.mahmoud.somimusic.playback.PlaybackService
import com.mahmoud.somimusic.playback.toMediaItem
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin

/**
 * The app as a listener meets it: shut without an account, open with one, and
 * quiet again once access ends.
 *
 * No access service is asked. The build under test is given an address that
 * doesn't exist (see .github/workflows/build-somimusic.yml), so what opens the
 * app is a saved session within its three offline days.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class AccessGateDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val sessions by lazy { AccessSessionStore(context) }

    @Before
    fun startSignedOut() {
        assumeTrue("Built for a real access service", BuildConfig.CLOUDFLARE_AUTH_URL.endsWith(".invalid"))
        // The backgrounds never stop moving, so waiting for them to is time lost.
        Configurator.getInstance().waitForIdleTimeout = 500
        signOut()
    }

    @After
    fun signOut() {
        sessions.clear()
        AccessGate.retry()
        await("signed out") { AccessGate.status.value == AccessGateStatus.Locked }
    }

    private fun signInOffline() {
        val now = System.currentTimeMillis()
        sessions.save("somi", "a-strong-password", AccessVerdict.Granted(now + TimeUnit.DAYS.toMillis(30), now))
        AccessGate.retry()
        await("open on the saved session") { AccessGate.status.value == AccessGateStatus.Authorized }
    }

    @Test
    fun withoutAnAccountThereIsNothingButTheSignIn() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText(R.string.access_gate_description)
            screenshot("sign-in")
            assertFalse("the app must not be there behind it", device.hasObject(By.desc(context.getString(R.string.studio_title))))
        }
    }

    @Test
    fun aSavedSessionOpensTheAppAndTheStudioWithoutInternet() {
        signInOffline()
        ActivityScenario.launch(MainActivity::class.java).use {
            val studio = By.desc(context.getString(R.string.studio_title))
            assertTrue("the home page", device.wait(Until.hasObject(studio), WAIT_MS))
            screenshot("home")
            device.findObject(studio).click()
            waitForText(R.string.studio_build_queue)
            screenshot("studio-dj")
            tap(R.string.studio_tab_hires)
            waitForText(R.string.studio_tune_current_track)
            screenshot("studio-hi-res")
            tap(R.string.studio_tab_settings)
            waitForText(R.string.studio_save_settings)
            screenshot("studio-settings")
            // Access ending takes the app away again, sheets and all.
            signOut()
            waitForText(R.string.access_gate_description)
            assertFalse(device.hasObject(By.text(context.getString(R.string.studio_tab_hires))))
        }
    }

    @Test
    fun thePlayerOpensOnASongAndShowsItsQueue() {
        signInOffline()
        val controller = connect()
        try {
            onMain {
                controller.setMediaItems(listOf(tone("first", 120), tone("second", 40)).map { it.toMediaItem() })
                controller.prepare()
                controller.play()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                val bar = device.wait(Until.findObject(By.text("first")), WAIT_MS)
                checkNotNull(bar) { "the song never showed in the bar" }.click()
                // The player's own texts are not among the app's resources.
                val queue = By.desc("Up next")
                assertTrue("the player", device.wait(Until.hasObject(queue), WAIT_MS))
                screenshot("player")
                device.findObject(queue).click()
                assertTrue("its queue", device.wait(Until.hasObject(By.text("second")), WAIT_MS))
                screenshot("player-queue")
            }
        } finally {
            onMain {
                controller.clearMediaItems()
                controller.release()
            }
        }
    }

    @Test
    fun musicPlaysThroughTheEqualizerTeachesTheDjAndStopsWithTheAccess() {
        signInOffline()
        val taste = File(context.filesDir, "somi_taste_history.json").apply { delete() }
        val controller = connect()
        try {
            onMain {
                controller.setMediaItems(listOf(tone("first", 7), tone("second", 40)).map { it.toMediaItem() })
                controller.prepare()
                controller.play()
            }
            await("music") { onMain { controller.isPlaying } }

            assertTrue("effects have a session to attach to", AppSettings.audioSessionId.value > 0)
            if (AudioEffect.queryEffects().any { it.type == AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING }) {
                await("the equalizer") { SomiAudioBridge.state.value == DspState.ACTIVE }
            }

            await("the second track") { onMain { controller.currentMediaItemIndex } == 1 }
            await("a line about the first") { taste.exists() && "first.wav" in taste.readText() }
            val learned = taste.readText()
            assertTrue(learned, "\"completionRatio\":1.0" in learned)
            assertTrue(learned, "\"skippedEarly\":false" in learned)

            signOut()
            await("silence") { !onMain { controller.playWhenReady } }
            onMain { controller.play() }
            Thread.sleep(1_500)
            assertFalse("play has no effect while signed out", onMain { controller.playWhenReady })
        } finally {
            onMain {
                controller.clearMediaItems()
                controller.release()
            }
        }
    }

    private fun connect(): MediaController {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val connecting = onMain { MediaController.Builder(context, token).buildAsync() }
        return connecting.get(30, TimeUnit.SECONDS)
    }

    /** A quiet sine wave in a file of the app's own, so that playing it needs no permission and no network. */
    private fun tone(name: String, seconds: Int): Song {
        val rate = 44_100
        val samples = rate * seconds
        val wav = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
        wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        wav.put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { wav.putShort((sin(2 * PI * 440 * it / rate) * 3_000).toInt().toShort()) }
        val file = File(context.filesDir, "$name.wav").apply { writeBytes(wav.array()) }
        val uri = "file://${file.path}"
        return Song(uri, name, "Device test", null, "0:%02d".format(seconds), localUri = uri)
    }

    private fun waitForText(resource: Int): UiObject2 {
        val text = context.getString(resource)
        return checkNotNull(device.wait(Until.findObject(By.text(text)), WAIT_MS)) { "\"$text\" never showed" }
    }

    private fun tap(resource: Int) = waitForText(resource).click()

    private fun screenshot(name: String) {
        // Long enough for a sheet to finish sliding in.
        Thread.sleep(1_000)
        val folder = File(context.getExternalFilesDir(null), "device-tests").apply { mkdirs() }
        device.takeScreenshot(File(folder, "$name.png"))
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (!condition()) {
            assertTrue("Waited in vain for $what", System.currentTimeMillis() < deadline)
            Thread.sleep(100)
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private companion object {
        /** Generous: an emulator on a shared machine, translating ARM code, takes its time. */
        const val WAIT_MS = 90_000L
    }
}
