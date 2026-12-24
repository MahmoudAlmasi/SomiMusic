package com.mahmoud.somimusic

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.core.os.LocaleListCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.mahmoud.somimusic.auth.AccessGate
import com.mahmoud.somimusic.auth.AccessSessionStore
import com.mahmoud.somimusic.auth.AccessVerdict
import com.mahmoud.somimusic.data.model.Song
import com.mahmoud.somimusic.data.settings.AppSettings
import com.mahmoud.somimusic.data.settings.ThemeMode
import com.mahmoud.somimusic.playback.PlaybackService
import com.mahmoud.somimusic.playback.toMediaItem
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.sin

/** Walks through the app and takes pictures; for looking at the design, not for checking anything. */
@RunWith(AndroidJUnit4::class)
class LookAroundTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private val folder by lazy { File(context.filesDir, "device-tests").apply { mkdirs() } }
    private var activity: ActivityScenario<MainActivity>? = null

    private fun shot(name: String, wait: Long = 1_500) { Thread.sleep(wait); android.util.Log.i("STEP", "picture $name"); device.takeScreenshot(File(folder, "$name.png")) }
    private var tag = "en"
    private var c0: MediaController? = null
    private var now = ""
    private val unit by lazy { minOf(device.displayWidth / 1080f, device.displayHeight / 2400f) }
    private fun z(of1080: Int) = (of1080 * unit).toInt()
    private fun top(): MainActivity {
        var found: MainActivity? = null
        main { found = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull() }
        return found ?: error("no activity in front")
    }
    // Not through the activity: that waits for a moment without a frame, and the sign-in and Home never have one here.
    private fun text(res: Int): String = context.createConfigurationContext(
        android.content.res.Configuration(context.resources.configuration).apply { setLocale(java.util.Locale.forLanguageTag(tag)) },
    ).getString(res)
    /** Back in front, if a step before has left the app. */
    private fun front() {
        if (device.currentPackageName == context.packageName) return
        android.util.Log.i("STEP", "was in ${device.currentPackageName}")
        device.pressHome(); Thread.sleep(1_500)
        context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(3_000)
    }
    /** Empty for all of them. */
    private val only = InstrumentationRegistry.getArguments().getString("steps").orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    private fun step(name: String, block: () -> Unit) {
        if (only.isNotEmpty() && name !in only) return
        android.util.Log.i("STEP", name)
        front()
        val from = System.currentTimeMillis()
        runCatching(block).onFailure { android.util.Log.e("STEP", "$name: $it"); shot("zz-failed-$name") }
        android.util.Log.i("STEP", "$name took ${(System.currentTimeMillis() - from) / 1000} s")
    }
    private fun tap(res: Int) { val t = text(res); (device.wait(Until.findObject(By.text(t)), 15_000) ?: device.findObject(By.desc(t)))!!.click(); Thread.sleep(1_200) }
    private fun up(times: Int = 1) = repeat(times) { device.swipe(z(540), z(1700), z(540), z(600), 20); Thread.sleep(700) }
    private fun down(times: Int = 1) = repeat(times) { device.swipe(z(540), z(700), z(540), z(1900), 12); Thread.sleep(400) }
    private fun main(block: () -> Unit) = inst.runOnMainSync(block)
    private fun press(t: String) { for (again in 0..4) { if (runCatching { reach(t).click() }.onFailure { if (it is IllegalStateException) throw it }.isSuccess) return; Thread.sleep(700) }; error("$t kept moving") }
    /** Scrolls until [t] is somewhere it can be tapped. */
    private fun reach(t: String): androidx.test.uiautomator.UiObject2 {
        // Told anew where everything is: after a scroll it is remembered where it was.
        fun seen() = runCatching { inst.uiAutomation.let { it.serviceInfo = it.serviceInfo }; device.findObjects(By.text(t)).firstOrNull { it.visibleCenter.y in z(270)..z(1950) } }.getOrNull()
        seen()?.let { return it }
        down(5); Thread.sleep(900)
        for (i in 0..24) { seen()?.let { return it }; device.swipe(z(540), z(1500), z(540), z(900), 30); Thread.sleep(700) }
        error("$t is not here")
    }

    private val sessions by lazy { AccessSessionStore(context) }
    private fun signIn() {
        val now = System.currentTimeMillis()
        sessions.save("mahmoud", "x", AccessVerdict.Granted(now + TimeUnit.DAYS.toMillis(212), now)); AccessGate.retry()
        device.wait(Until.hasObject(By.desc(text(R.string.studio_title))), 90_000)
        Thread.sleep(7_000)
    }
    private fun open() { activity = ActivityScenario.launch(MainActivity::class.java); Thread.sleep(3_000) }
    private fun language(to: String) { android.util.Log.i("STEP", "language $to"); tag = to; main { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(to)) }; Thread.sleep(6_000) }

    /** Eleven months of listening on disk and the twelfth in hand, so that every card of the story has something to tell. */
    private fun aYear() {
        val people = listOf(
            Triple("Nova Lane", "Synthwave", listOf("Amber Lights", "Low Tide", "Paper Lanterns")),
            Triple("گروه شب‌تاب", "Persian Pop", listOf("خیابان خیس", "تا صبح بمان")),
            Triple("Kaveh Arman", "Indie Folk", listOf("Harbour Wind", "Salt Road")),
            Triple("Lina Roth", "Jazz", listOf("Nights in Bornheim", "Glass Elevator")),
            Triple("Die Nachtschicht", "Electronic", listOf("Kaffee um vier", "Letzte Bahn")),
            Triple("Orla Finch", "Singer-Songwriter", listOf("Field Recording", "Slow Orbit")),
        )
        val names = listOf("Night Drive", "شب‌های تابستان", "Harbour Season", "After Hours", "Schichtende", "Quiet Machines")
        val songs = people.flatMapIndexed { i, (artist, _, titles) -> titles.mapIndexed { j, title -> i to tone(title, artist, (i * 5 + j * 3) % 9).copy(albumName = names[i]) } }
        val json = kotlinx.serialization.json.Json { encodeDefaults = true }
        val folder = File(context.filesDir, "listening").apply { mkdirs() }
        val now = System.currentTimeMillis()
        for (m in 1..11) {
            val month = java.time.YearMonth.of(java.time.LocalDate.now().year, m)
            val days = (1..month.lengthOfMonth()).filter { (it * 7 + m * 3) % 5 != 0 }
            val perDay = sortedMapOf<Int, Long>()
            val tracks = songs.mapIndexed { k, (i, song) ->
                val plays = 6 + (k * 11 + m * 17) % 37 + if (k == (m * 5) % songs.size) 40 else 0 + if (k == 0) 22 else 0
                val own = mutableMapOf<String, com.mahmoud.somimusic.data.stats.DayStats>()
                repeat(plays) { n ->
                    var day = days[(n * 13 + k * 5 + m) % days.size]
                    if (m == 10 && n % 3 == 0) day = 17
                    perDay[day] = (perDay[day] ?: 0L) + 214_000L
                    own.getOrPut("$month-%02d".format(java.util.Locale.ROOT, day)) { com.mahmoud.somimusic.data.stats.DayStats() }.also { it.ms += 214_000L; it.plays++ }
                }
                i to com.mahmoud.somimusic.data.stats.TrackEntry(song.videoId, song.title, song.artist, song.albumName, art = song.thumbnailUrl, ms = plays * 214_000L, plays = plays, last = now, days = own)
            }
            fun sums(name: (Int) -> String, sub: (Int) -> String?) = tracks.groupBy { it.first }.map { (i, all) ->
                com.mahmoud.somimusic.data.stats.NameEntry(name(i), sub(i), all.first().second.art, ms = all.sumOf { it.second.ms }, plays = all.sumOf { it.second.plays })
            }
            val total = perDay.values.sum()
            val hours = List(24) { h -> val away = minOf((h - 23 + 24) % 24, (23 - h + 24) % 24); (total * maxOf(0.004, 0.17 - away * 0.028)).toLong() }
            val bucket = com.mahmoud.somimusic.data.stats.StoredBucket(1, month.toString(), tracks.map { it.second }, sums({ people[it].first }, { null }), sums({ names[it] }, { people[it].first }), hours, perDay)
            File(folder, "$month.json").writeText(json.encodeToString(com.mahmoud.somimusic.data.stats.StoredBucket.serializer(), bucket))
        }
        songs.forEachIndexed { k, (_, song) -> repeat(9 - k / 2) { com.mahmoud.somimusic.data.stats.ListeningStats.record(song, 214_000L, true) } }
        com.mahmoud.somimusic.data.stats.ListeningStats.flush()
        File(context.filesDir, "artist_facts.json").writeText(people.joinToString(",", """{"version":2,"artists":[""", "]}") { (artist, genre, _) -> """{"key":"${artist.lowercase()}","genres":["$genre"],"genresAt":$now,"cardAt":$now}""" })
        com.mahmoud.somimusic.data.stats.ArtistFacts.init(context)
        Thread.sleep(3_000)
    }

    private fun play(): MediaController {
        var r: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
        main { r = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync() }
        val c = r!!.get(30, TimeUnit.SECONDS)
        main {
            c.setMediaItems(listOf(
                tone("Amber Lights", "Nova Lane", 0),
                tone("Harbour Wind", "Kaveh Arman", 1),
                tone("Nights in Bornheim", "Lina Roth", 2),
                tone("Kitchen Tape", "Somi", -1),
            ).map { it.toMediaItem() })
            c.prepare(); c.play()
        }
        Thread.sleep(6_000)
        return c
    }

    @Test
    fun lookAround() {
        Configurator.getInstance().waitForIdleTimeout = 500
        // A tidy status bar.
        fun demo(command: String) = device.executeShellCommand("am broadcast -a com.android.systemui.demo -e command $command")
        device.executeShellCommand("settings put global sysui_demo_allowed 1")
        demo("enter"); demo("clock -e hhmm 1007"); demo("battery -e level 100 -e plugged false"); demo("network -e wifi show -e level 4 -e fully true"); demo("network -e mobile hide"); demo("notifications -e visible false")
        sessions.clear(); AccessGate.retry()
        open()
        main { AppSettings.setDisableArtistVideo(true) } // The emulator has no decoder that keeps up with it.
        step("sign-in") {
            device.wait(Until.hasObject(By.text(text(R.string.access_gate_description))), 60_000); shot("a1-sign-in")
            val f = device.findObjects(By.clazz("android.widget.EditText")); f[0].text = "mahmoud"; f[1].text = "wrong-password"
            shot("a2-sign-in-typed")
        }
        signIn()
        shot("b1-home")
        step("home") { up(); shot("b2-home-2"); up(2); shot("b3-home-3"); down(6) }
        step("explore") { tap(R.string.explore); shot("c1-explore", 6_000); up(); shot("c2-explore-2") }
        step("moods") {
            val page = kotlinx.coroutines.runBlocking { com.mahmoud.somimusic.data.YtMusicRepository.moodAndGenres() }.getOrThrow()
            page.flatMap { it.items }.filter { it.mood != null }.forEach { android.util.Log.i("STEP", "MOOD ${it.title} is ${it.mood}") }
            for (mood in listOf("LOVE", "PARTY", "FITNESS", "FEELING_BLUE", "CHILL").map { com.mahmoud.somimusic.data.model.TopPickMood.valueOf(it) }) {
                val songs = kotlinx.coroutines.runBlocking { com.mahmoud.somimusic.data.TopPicks.queue(com.mahmoud.somimusic.data.TopPicks.moodStation(mood)) }
                android.util.Log.i("STEP", "STATION $mood ${songs.fold({ "${it.size} songs, first ${it.firstOrNull()?.title}" }, { "failed ${it.toString().take(120)}" })}")
            }
        }
        step("radio") { tap(R.string.radio); shot("d1-radio", 3_000); up(2); shot("d3-radio-2"); down(3) }
        step("history") { tap(R.string.library); device.findObject(By.desc(text(R.string.listening_history)))?.click(); shot("d2-history", 3_000); device.pressBack(); Thread.sleep(1_500) }
        step("library") { tap(R.string.library); shot("e1-library", 3_000) }
        step("search") {
            tap(R.string.search); shot("f1-search", 3_000)
            device.findObject(By.clazz("android.widget.EditText")).text = "Vivaldi"; device.pressEnter(); shot("f2-search-results", 9_000)
        }
        step("album") {
            device.findObject(By.text("Albums"))!!.click(); shot("f3-search-albums", 5_000)
            device.click(z(400), z(625)); shot("n1-album", 8_000); up(); shot("n2-album-2"); device.pressBack(); Thread.sleep(2_000)
        }
        step("back home") { device.pressBack(); Thread.sleep(1_000); front(); if (!device.hasObject(By.text(text(R.string.home)))) device.pressBack(); tap(R.string.home) }
        step("settings") {
            device.findObject(By.desc(text(R.string.switch_account))).click(); shot("g1-settings", 3_000)
            up(); shot("g2-settings-2"); up(4); shot("g3-settings-end"); down(7)
            device.pressBack(); Thread.sleep(1_500)
        }
        fun home() { for (i in 0..7) { front(); if (device.hasObject(By.desc(text(R.string.switch_account))) && device.hasObject(By.text(text(R.string.home)))) { tap(R.string.home); Thread.sleep(1_200); if (device.hasObject(By.desc(text(R.string.switch_account)))) return }; device.pressBack(); Thread.sleep(1_200) } }
        step("settings pages") {
            val pages = com.mahmoud.somimusic.ui.screens.SettingsCategory.entries.filter { it.name in setOf("YOUR_DATA", "LANGUAGE") }.map { it.title } + listOf(R.string.about)
            pages.forEachIndexed { i, page -> runCatching {
                android.util.Log.i("STEP", "page ${text(page)}")
                home(); device.findObject(By.desc(text(R.string.switch_account))).click(); Thread.sleep(2_000)
                press(text(page)); shot("h%02d-page".format(i), 1_500); up(); shot("h%02d-page-2".format(i), 700)
                if (page == R.string.appearance) { up(3); shot("h%02d-page-3".format(i), 700) }
                if (page == R.string.about) { press(text(R.string.credits)); shot("h%02d-credits".format(i), 2_000) }
            }.onFailure { android.util.Log.e("STEP", "${text(page)}: $it"); shot("zz-page-$i") } }
            runCatching { home(); device.findObject(By.desc(text(R.string.switch_account))).click(); Thread.sleep(2_000); press(text(R.string.playback)); press(text(R.string.equalizer)); shot("h20-equalizer", 2_000); up(); shot("h21-equalizer-2") }.onFailure { android.util.Log.e("STEP", "equalizer: $it") }
            home()
        }
        step("library pages") {
            home(); tap(R.string.library); tap(R.string.local_music); shot("e2-local", 3_000); device.pressBack(); Thread.sleep(1_200)
            tap(R.string.downloads); shot("e3-downloads", 3_000); device.pressBack(); Thread.sleep(1_200); home()
        }
        step("studio") {
            for (i in 0..3) if (!device.hasObject(By.desc(text(R.string.studio_title)))) { device.pressBack(); Thread.sleep(1_000); front() }
            device.findObject(By.desc(text(R.string.studio_title))).click(); shot("o1-studio", 2_500)
            tap(R.string.studio_tab_hires); shot("o2-studio-sound"); tap(R.string.studio_tab_settings); shot("o3-studio-cloud")
            device.pressBack(); Thread.sleep(1_500)
        }

        fun vm() = androidx.lifecycle.ViewModelProvider(top())[com.mahmoud.somimusic.ui.MainViewModel::class.java]
        fun note(what: String) { android.util.Log.i("STEP", "NOTE " + what.take(1500)) }
        fun find(t: String, wait: Long = 10_000): androidx.test.uiautomator.UiObject2? = device.wait(Until.findObject(By.text(t)), wait)
        /** Taps what is called [t], again if the page moved under the finger. */
        fun touch(t: String, long: Boolean = false) {
            for (again in 0..4) { if (runCatching { find(t)!!.let { if (long) it.longClick() else it.click() } }.isSuccess) { Thread.sleep(1_000); return }; Thread.sleep(700) }
            error("no $t to touch")
        }
        fun rows() = (vm().results.value as? com.mahmoud.somimusic.data.model.UiState.Success)?.data.orEmpty()
        fun titles() = rows().mapNotNull {
            when (it) {
                is com.mahmoud.somimusic.data.model.SearchResult.Track -> it.song.title
                is com.mahmoud.somimusic.data.model.SearchResult.TopTrack -> it.song.title
                is com.mahmoud.somimusic.data.model.SearchResult.Browse -> it.item.title
            }
        }
        /** What the app's own search came back with. */
        fun results(): String = when (val r = vm().results.value) {
            is com.mahmoud.somimusic.data.model.UiState.Success -> "${r.data.size} rows, first ${titles().take(3)}"
            is com.mahmoud.somimusic.data.model.UiState.Error -> "error: ${r.message}"
            else -> r.toString()
        }
        fun type(t: String) { for (again in 0..4) { if (runCatching { device.wait(Until.findObject(By.clazz("android.widget.EditText")), 8_000)!!.let { it.click(); Thread.sleep(500); it.text = t } }.isSuccess) return; Thread.sleep(600) } }
        /** Types [t], sends it off and waits for the answer. */
        fun search(t: String) {
            vm().let { v -> main { v.onQueryChange("") } }; Thread.sleep(500)
            type(t); Thread.sleep(700); device.pressEnter()
            for (i in 0..20) { Thread.sleep(700); if (vm().results.value.let { it != null && it !is com.mahmoud.somimusic.data.model.UiState.Loading }) break }
            Thread.sleep(2_500); note("'$t': ${results()}")
        }
        /** A row that can be reached with a finger: not the one under the player. */
        fun row(): String = titles().firstOrNull { t -> device.findObjects(By.text(t)).any { it.visibleCenter.y in z(300)..z(1700) } } ?: error("no row to be seen of ${titles().take(4)}")
        fun queue(): String {
            var said = ""
            main { said = c0?.let { c -> "at ${c.currentMediaItemIndex} of ${c.mediaItemCount}, ${c.playbackState}/${c.isPlaying}, ${c.currentPosition / 1000} s of ${c.duration / 1000}, ${c.playerError?.let { "${it.errorCodeName}: ${it.message}" }}: " + (0 until c.mediaItemCount).joinToString(" | ") { i -> c.getMediaItemAt(i).let { "${it.mediaId} ${it.mediaMetadata.title.toString().take(34)} - ${it.mediaMetadata.artist.toString().take(20)} [${it.mediaMetadata.extras?.getString("somimusic.playbackSourceType")}]" } } } ?: "no player" }
            return said
        }
        fun player() {
            if (c0 != null) return
            var r: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
            main { r = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync() }
            c0 = r!!.get(30, TimeUnit.SECONDS)
        }
        fun page(): String = vm().detailStack.value.lastOrNull()?.let { "${it.title} (${it.browseId}): ${it.songs.let { s -> if (s is com.mahmoud.somimusic.data.model.UiState.Success) "${s.data.size} songs" else s.toString() }}, shelves ${it.sections.map { s -> "${s.title} ${s.items.size}" }}, ${it.videos.size} videos, more ${it.moreVideos != null}, first ${it.videos.take(3).map { v -> "${v.song.title.take(40)} - ${v.song.artist} ${v.song.durationText} (${v.note})" }}, about ${it.description?.take(60)}, ${it.subscriberCountText}" } ?: "no page"
        step("youtube") {
            player()
            tap(R.string.search); touch("YouTube"); type("how volcanoes w"); Thread.sleep(3_500); note("completions ${vm().suggestions.value}")
            search("how volcanoes work")
            val first = row(); touch(first); Thread.sleep(9_000); note("queue ${queue()}"); shot("y06-playing", 500)
            Thread.sleep(12_000); note("queue ${queue()}")
            main { c0?.currentMediaItem?.mediaMetadata?.title?.toString()?.let { now = it } }
            runCatching { device.findObjects(By.text(now)).maxByOrNull { it.visibleBounds.top }!!.click() }; shot("y07-player", 5_000)
            device.findObject(By.desc("Up next"))?.click(); shot("y08-next", 3_000); device.findObject(By.desc("Up next"))?.click(); Thread.sleep(1_200); device.pressBack(); Thread.sleep(1_500)
            search("vivaldi winter live"); shot("y13-concert", 500)
            touch("YT Music"); Thread.sleep(6_000); note("music ${results()}"); touch("YouTube"); note("back at once: ${results()}"); shot("y14-back", 300)
            vm().let { v -> main { v.onQueryChange("") } }; shot("y12-recent", 2_000)
        }
        step("station") {
            search("glass blowing"); val t = row(); touch(t, long = true); shot("y15-menu", 1_500); touch("Start radio"); Thread.sleep(9_000); note("station of $t: ${queue()}"); shot("y16-station", 500)
        }
        step("channel") {
            for (term in listOf("ted talk sleep")) {
                search(term); val t = row(); note("channel of $t")
                touch(t, long = true); touch("Open channel"); Thread.sleep(9_000); note("page ${page()}"); shot("y17-channel-${term.take(3)}", 800)
                up(2); shot("y18-channel-${term.take(3)}-2", 1_500); up(12); Thread.sleep(4_000); up(8); Thread.sleep(4_000); note("further ${page()}"); shot("y19-channel-${term.take(3)}-end", 500)
                val v = vm().detailStack.value.lastOrNull()?.videos.orEmpty().map { it.song.title }.firstOrNull { x -> device.findObjects(By.text(x)).any { it.visibleCenter.y in z(300)..z(1700) } }
                if (v != null) { touch(v); Thread.sleep(8_000); note("played $v: ${queue()}"); shot("y1a-channel-${term.take(3)}-playing", 300) }
                main { c0?.stop(); c0?.clearMediaItems() }
                for (i in 0..3) { if (vm().detailStack.value.lastOrNull() == null) break; device.pressBack(); Thread.sleep(1_500) }
            }
            val known = kotlinx.coroutines.runBlocking { com.mahmoud.somimusic.data.YtMusicRepository.artistPage("UCOk7HUt3DYggArZil3LYK6g") }
            note("StonerBang: ${known.fold({ "${it.songs.size} songs, ${it.sections.map { s -> s.title to s.items.size }}, ${it.videos.size} videos" }, { it.toString().take(200) })}")
        }
        step("links") {
            player()
            fun open(url: String) { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).setPackage(context.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(12_000) }
            open("https://www.youtube.com/watch?v=VNGUdObDoLk"); note("a video link: ${queue()}")
            open("https://music.youtube.com/watch?v=lYBUbBu4W08"); note("a music link: ${queue()}")
            open("https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"); note("a playlist link: ${page()}"); shot("y22-playlist-link", 500)
            for (i in 0..3) { if (vm().detailStack.value.lastOrNull() == null) break; device.pressBack(); Thread.sleep(1_500) }
            main { c0?.stop(); c0?.clearMediaItems() }
        }
        step("languages") {
            home(); device.findObject(By.desc(text(R.string.switch_account)))!!.click(); Thread.sleep(2_000)
            press(text(com.mahmoud.somimusic.ui.screens.SettingsCategory.LANGUAGE.title)); shot("y30-language", 1_500)
            press(text(R.string.app_language)); shot("y31-languages", 1_500); device.pressBack(); Thread.sleep(1_000); home()
        }
        step("youtube-de") {
            fun shelves() = (vm().home.value as? com.mahmoud.somimusic.data.model.UiState.Success)?.data.orEmpty().map { it.title }.take(9)
            home(); note("home before ${shelves()}")
            tag = "de"; main { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("de")) }; Thread.sleep(14_000)
            note("home after ${shelves()}, chips ${vm().homeChips.value.map { it.title }}"); shot("y40-de-home", 500); up(2); shot("y41-de-home-2", 2_000); up(3); shot("y41-de-home-3", 1_500); down(6)
            tap(R.string.explore); shot("y42-de-explore", 7_000); tap(R.string.library); shot("y42-de-library", 2_500)
            tap(R.string.search); touch("YT Music"); search("vivaldi"); shot("y45-de-music", 500); up(2); shot("y46-de-music-2", 1_500); down(4)
            for (one in listOf("Videos")) { touch(one); Thread.sleep(6_000); note("$one ${results()}"); shot("y47-de-${one.take(5)}", 300) }
            touch("YouTube"); search("wie entsteht ein vulkan"); touch(row(), long = true); shot("y4a-de-menu", 1_500); touch("Kanal öffnen"); shot("y4b-de-channel", 9_000)
            for (i in 0..3) { if (vm().detailStack.value.lastOrNull() == null) break; device.pressBack(); Thread.sleep(1_500) }
            touch("YT Music"); Thread.sleep(3_000); touch("Künstler"); Thread.sleep(4_000); touch(row()); shot("y48-de-artist", 9_000); note("artist ${page()}"); up(6); shot("y49-de-artist-end", 1_500)
            for (i in 0..3) { if (vm().detailStack.value.lastOrNull() == null) break; device.pressBack(); Thread.sleep(1_500) }
            vm().let { v -> main { v.onQueryChange("") } }; Thread.sleep(800); home()
        }
        step("german") {
            if (tag != "de") language("de")
            fun settings() { for (i in 0..3) { home(); device.findObject(By.desc(text(R.string.switch_account)))?.click(); if (device.wait(Until.hasObject(By.text(text(R.string.settings))), 6_000)) { Thread.sleep(1_500); return } }; error("no settings") }
            runCatching { settings(); shot("y50-de-settings"); up(5); shot("y51-de-settings-end") }
            for (category in com.mahmoud.somimusic.ui.screens.SettingsCategory.entries.filter { it.name in setOf("NONE") }) runCatching {
                settings(); press(text(category.title)); shot("y52-de-${category.name.lowercase().take(9)}", 1_200); up(3); shot("y52-de-${category.name.lowercase().take(9)}-2", 900)
            }.onFailure { android.util.Log.e("STEP", "${category.name}: $it"); shot("zz-${category.name.lowercase().take(9)}", 300) }
            for ((i, rows) in listOf(listOf(R.string.on_wifi), listOf(R.string.downloads, R.string.download_quality), listOf(R.string.appearance, R.string.lyrics_sources), listOf(R.string.playback, R.string.automix_performance), listOf(R.string.content_preferences, R.string.customize_home)).withIndex()) runCatching {
                settings(); for (row in rows) press(text(row)); shot("y53-de-$i", 2_000)
            }.onFailure { android.util.Log.e("STEP", "${rows.map { text(it) }}: $it"); shot("zz-row-$i", 300) }
            runCatching { home(); device.findObject(By.desc(text(R.string.studio_title)))!!.click(); shot("y55-de-studio", 3_000); tap(R.string.studio_tab_hires); shot("y56-de-studio-sound"); device.pressBack(); Thread.sleep(1_500) }.onFailure { android.util.Log.e("STEP", "studio: $it") }
            home(); language("en")
        }
        step("persian phone") {
            fun phone(tags: String) {
                val auto = inst.uiAutomation
                auto.adoptShellPermissionIdentity("android.permission.CHANGE_CONFIGURATION", "android.permission.WRITE_SETTINGS")
                try {
                    val am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
                    val config = am.javaClass.getMethod("getConfiguration").invoke(am) as android.content.res.Configuration
                    config.setLocales(android.os.LocaleList.forLanguageTags(tags))
                    android.content.res.Configuration::class.java.getField("userSetLocale").setBoolean(config, true)
                    am.javaClass.getMethod("updatePersistentConfiguration", android.content.res.Configuration::class.java).invoke(am, config)
                } finally { auto.dropShellPermissionIdentity() }
                Thread.sleep(9_000)
            }
            fun said() {
                val on = top(); val l = on.resources.configuration.locales
                note("phone ${androidx.core.app.LocaleManagerCompat.getSystemLocales(context).toLanguageTags()}, app set to '${AppCompatDelegate.getApplicationLocales().toLanguageTags()}', shown in ${l.toLanguageTags()}, from the right ${on.resources.configuration.layoutDirection}, chosen '${com.mahmoud.somimusic.data.settings.AppLanguages.chosen(context)}', youtube in ${com.mahmoud.somimusic.data.innertube.Innertube.currentLanguage}, 1234 is ${java.text.NumberFormat.getInstance().format(1234)}")
            }
            main { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }; Thread.sleep(5_000)
            said(); phone("fa-IR"); front(); said(); shot("y60-persian-phone", 6_000)
            tag = "en"; home()
            device.findObject(By.desc(text(R.string.switch_account)))!!.click(); Thread.sleep(2_000); press(text(com.mahmoud.somimusic.ui.screens.SettingsCategory.LANGUAGE.title)); press(text(R.string.app_language)); shot("y62-persian-phone-language", 1_500); device.pressBack(); home()
            device.pressHome(); Thread.sleep(1_500); phone("de-DE"); front(); Thread.sleep(6_000); said(); shot("y63-german-phone", 6_000); device.pressHome(); Thread.sleep(1_500)
            phone("fa-IR,de-DE"); front(); Thread.sleep(8_000); said(); shot("y64-persian-german-phone", 3_000); device.pressHome(); Thread.sleep(1_500)
            phone("en-US"); front(); said()
        }
        step("sheets") {
            home(); tap(R.string.search); touch("YT Music"); search("vivaldi winter"); touch(row(), long = true); shot("s1-menu", 1_500)
            device.pressBack(); Thread.sleep(1_500)
            vm().let { v -> main { v.onQueryChange("") } }; Thread.sleep(800); home()
        }
        /** The app light on a dark phone: the other way round. */
        step("light sheets") {
            device.executeShellCommand("cmd uimode night yes"); main { AppSettings.setThemeMode(ThemeMode.LIGHT) }; Thread.sleep(6_000); home(); shot("s3-light-home", 2_000)
            device.findObject(By.desc(text(R.string.studio_title)))!!.click(); shot("s4-light-studio", 3_000); device.pressBack(); Thread.sleep(1_500)
            val l = play(); tap(R.string.search); touch("YT Music"); search("vivaldi winter"); shot("s7-light-search", 500); touch(row(), long = true); shot("s8-light-menu", 1_500); device.pressBack(); Thread.sleep(1_500)
            device.findObject(By.text("Amber Lights"))!!.click(); shot("s5-light-player", 5_000)
            runCatching { device.findObject(By.desc("Lyrics"))?.click(); shot("s6-light-lyrics", 3_000); device.pressBack(); Thread.sleep(1_000) }
            main { l.stop(); l.clearMediaItems(); l.release() }; device.pressBack(); Thread.sleep(1_500)
            device.executeShellCommand("cmd uimode night no"); main { AppSettings.setThemeMode(ThemeMode.DARK) }; Thread.sleep(6_000); home()
        }
        var c: MediaController? = null
        step("playing") {
            c = play(); shot("i1-home-playing")
            device.openNotification(); shot("i2-notification", 4_000); device.pressBack(); Thread.sleep(1_500)
            device.findObject(By.text("Amber Lights"))!!.click(); shot("i3-player", 4_000)
            device.findObject(By.desc("Shuffle"))?.click(); device.findObject(By.desc("Repeat"))?.click(); shot("i7-modes", 1_500); device.findObject(By.desc("Pause"))?.click(); shot("i8-paused", 1_500)
            device.findObject(By.desc("Play"))?.click(); Thread.sleep(800); device.findObject(By.desc("Next"))?.click(); shot("i9-next", 3_500); device.findObject(By.desc("Previous"))?.click(); Thread.sleep(2_500)
            device.findObject(By.desc("Shuffle"))?.click(); device.findObject(By.desc("Repeat"))?.click(); Thread.sleep(500); device.findObject(By.desc("Repeat"))?.click()
            device.findObject(By.desc("More"))?.click(); shot("i5-menu", 2_500)
            runCatching { touch(text(R.string.add_to_playlist)); shot("s2-playlists", 3_500); device.pressBack(); Thread.sleep(1_500) }.onFailure { android.util.Log.e("STEP", "playlists: $it") }
            if (device.findObject(By.desc("Up next")) == null) device.pressBack(); Thread.sleep(1_000)
            main { c!!.play() }; Thread.sleep(1_500)
            device.findObject(By.desc("Up next"))?.click(); shot("i4-queue", 2_500); device.findObject(By.desc("Up next"))?.click(); Thread.sleep(1_500)
            main { c!!.seekTo(0, 27_000) }
            device.setOrientationLeft(); shot("m1-land-player", 4_000); device.setOrientationNatural(); Thread.sleep(3_000)
            device.findObject(By.desc("Lyrics"))?.click(); shot("i6-lyrics", 4_500); device.click(z(540), z(1500)); Thread.sleep(800); device.findObject(By.desc("Close lyrics"))?.click(); Thread.sleep(1_500)
            main { c!!.seekTo(3, 40_000); c!!.play() }; shot("ia-no-cover", 3_500)
            device.pressBack(); shot("ib-no-cover-home", 2_000); main { c!!.seekTo(0, 9_000); c!!.play() }; Thread.sleep(2_500)
        }
        aYear()
        /** Every card, left standing until it has finished arriving; [ahead] is the side that goes on. */
        fun story(name: String, ahead: Int, cards: Int = 13) {
            language("de"); language(tag.let { if (name.contains("fa")) "fa" else "en" }); home(); Thread.sleep(5_000); shot("$name-0-home")
            val pill = device.findObject(By.descContains(text(R.string.replay))) ?: error("no pill")
            android.util.Log.i("STEP", "opening the story"); pill.click(); Thread.sleep(2_500)
            for (i in 1..cards) { shot("$name-%02d".format(java.util.Locale.ROOT, i), 6_000); device.click(z(ahead), z(1200)) }
            Thread.sleep(1_000); shot("$name-closed"); device.pressBack(); Thread.sleep(1_500)
        }
        fun page(name: String, ahead: Int) {
            home(); device.findObject(By.desc(text(R.string.switch_account))).click(); Thread.sleep(3_000)
            press(text(R.string.your_data)); Thread.sleep(1_500); press(text(R.string.replay)); shot("$name-1", 5_000); up(); shot("$name-2", 1_500); up(2); shot("$name-3", 1_500)
            down(5); Thread.sleep(1_500); device.findObject(By.text(text(R.string.play_your_replay)))!!.click(); Thread.sleep(2_000)
            for (i in 1..8) { shot("$name-story-$i", 2_000); device.click(z(ahead), z(1200)) }
            Thread.sleep(1_000); device.pressBack()
        }
        /** Each card as it is shared: everything in its place, and nothing moving. */
        fun stills(name: String, cards: List<com.mahmoud.somimusic.ui.replay.year.YearSlide> = com.mahmoud.somimusic.ui.replay.year.YearSlide.entries.drop(1), sleeves: Int = 99) {
            val slide = androidx.compose.runtime.mutableStateOf(cards.first())
            val on = top()
            main {
                on.setContent {
                    com.mahmoud.somimusic.ui.theme.SomiMusicTheme(darkTheme = true) {
                        val whole = com.mahmoud.somimusic.ui.replay.year.rememberReplayYear(true)
                        val year = androidx.compose.runtime.remember(whole, sleeves) {
                            if (whole == null || sleeves == 99) whole else com.mahmoud.somimusic.ui.replay.year.ReplayYear(whole.data.copy(summary = whole.data.summary.copy(
                                songs = whole.data.summary.songs.mapIndexed { i, it -> if (i < sleeves) it else it.copy(song = it.song.copy(thumbnailUrl = null)) },
                                albums = whole.data.summary.albums.map { it.copy(artworkUrl = null) },
                            )))
                        }
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).systemBarsPadding()) {
                            if (year != null) com.mahmoud.somimusic.ui.replay.StoryFrame {
                                androidx.compose.runtime.key(slide.value) { com.mahmoud.somimusic.ui.replay.year.YearCardStill(year, slide.value, androidx.compose.ui.Modifier.fillMaxSize()) }
                            }
                        }
                    }
                }
            }
            Thread.sleep(7_000)
            cards.forEach { card -> main { slide.value = card }; shot("$name-%02d-${card.name.lowercase()}".format(java.util.Locale.ROOT, card.ordinal), 2_500) }
        }
        val year = kotlinx.coroutines.runBlocking { com.mahmoud.somimusic.data.stats.ListeningStats.summary(com.mahmoud.somimusic.data.stats.ReplayPeriod.THIS_YEAR) }
        val week = kotlinx.coroutines.runBlocking { com.mahmoud.somimusic.data.stats.ListeningStats.summary(com.mahmoud.somimusic.data.stats.ReplayPeriod.THIS_WEEK) }
        /** The ordinary Replay's cards, each opened by itself. */
        fun pages(name: String) {
            val shown = androidx.compose.runtime.mutableStateOf(com.mahmoud.somimusic.ui.replay.ReplayStoryPage.INTRO to year)
            val on = top()
            main {
                on.setContent {
                    com.mahmoud.somimusic.ui.theme.SomiMusicTheme(darkTheme = true) {
                        androidx.compose.runtime.key(shown.value) {
                            com.mahmoud.somimusic.ui.replay.ReplayStories(summary = shown.value.second, start = shown.value.first, onClose = {}, onShare = {})
                        }
                    }
                }
            }
            Thread.sleep(4_000)
            com.mahmoud.somimusic.ui.replay.ReplayStoryPage.entries.filter { it.name in setOf("GENRES", "SUMMARY") }.forEach { page -> main { shown.value = page to year }; shot("$name-%02d-${page.name.lowercase()}".format(java.util.Locale.ROOT, page.ordinal), 3_000) }
            main { shown.value = com.mahmoud.somimusic.ui.replay.ReplayStoryPage.SUMMARY to week }; shot("$name-09-week", 3_000)
        }
        /** The pictures that are sent. */
        fun posters(name: String) {
            val on = top()
            com.mahmoud.somimusic.ui.replay.ReplayStoryPage.entries.filter { it.name in setOf("SONGS", "GENRES", "SUMMARY") }.forEach { page ->
                val drawn = kotlinx.coroutines.runBlocking { com.mahmoud.somimusic.ui.replay.renderReplayPoster(on, year, "Mahmoud", "01/26", page) }
                File(folder, "$name-${page.name.lowercase()}.png").outputStream().use { drawn.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        step("en") { language("en"); posters("u5-en"); pages("u6-en"); stills("u7-en") }
        step("widgets") {
            val d = context.resources.displayMetrics.density
            val all = Bitmap.createBitmap((700 * d).toInt(), (520 * d).toInt(), Bitmap.Config.ARGB_8888); val canvas = Canvas(all); canvas.drawColor(0xFF5B6B7A.toInt())
            main {
                fun draw(layout: Int, x: Int, y: Int, w: Int, h: Int, playing: Boolean) {
                    val v = android.view.LayoutInflater.from(context).inflate(layout, android.widget.FrameLayout(context), false)
                    v.findViewById<android.widget.ImageView>(R.id.widget_toggle)?.setImageResource(if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
                    v.findViewById<android.widget.TextView>(R.id.widget_title)?.text = "Amber Lights"; v.findViewById<android.widget.TextView>(R.id.widget_artist)?.text = "Nova Lane"
                    v.measure(android.view.View.MeasureSpec.makeMeasureSpec((w * d).toInt(), android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec((h * d).toInt(), android.view.View.MeasureSpec.EXACTLY))
                    v.layout(0, 0, v.measuredWidth, v.measuredHeight); canvas.save(); canvas.translate(x * d, y * d); v.draw(canvas); canvas.restore()
                }
                draw(R.layout.widget_media_wide, 15, 15, 330, 150, true); draw(R.layout.widget_media_wide_preview, 355, 15, 330, 150, true)
                draw(R.layout.widget_media_compact, 15, 180, 160, 160, false); draw(R.layout.widget_media_compact_preview, 355, 180, 160, 160, true)
                draw(R.layout.widget_media_pill, 15, 360, 330, 78, true); draw(R.layout.widget_media_pill_preview, 355, 360, 330, 78, true)
            }
            File(folder, "w1-widgets.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        step("light") {
            main { AppSettings.setThemeMode(ThemeMode.LIGHT) }
            shot("j1-light-home", 3_000)
            device.findObject(By.desc(text(R.string.switch_account)))?.click(); shot("j2-light-settings", 3_000); device.pressBack(); Thread.sleep(1_500)
            tap(R.string.home); shot("j3-light-home-2", 2_000)
            device.findObject(By.text("Amber Lights"))?.click(); shot("j4-light-player", 3_000); device.pressBack(); Thread.sleep(1_500)
            main { AppSettings.setThemeMode(ThemeMode.DARK) }; Thread.sleep(1_500)
        }
        step("persian") {
            language("fa"); shot("k1-fa-home", 5_000); runCatching { tap(R.string.search); shot("k0-fa-search", 2_000); device.pressBack(); Thread.sleep(800); tap(R.string.home) }
            device.findObject(By.desc(text(R.string.switch_account)))?.click(); shot("k2-fa-settings", 3_000); up(5); shot("k3-fa-settings-end"); device.pressBack(); Thread.sleep(1_500)
            device.findObject(By.desc(text(R.string.studio_title)))?.click(); shot("k4-fa-studio", 2_500); device.pressBack(); Thread.sleep(1_500)
            device.findObject(By.text("Amber Lights"))?.click(); shot("k5-fa-player", 4_000); device.pressBack()
            sessions.clear(); AccessGate.retry(); shot("k6-fa-sign-in", 5_000)
            language("en")
        }
        main { c?.stop(); c?.clearMediaItems(); c?.release() }
        signIn()
        step("artist") {
            tap(R.string.search); Thread.sleep(1_000)
            device.findObject(By.clazz("android.widget.EditText")).text = "Vivaldi"; device.pressEnter(); Thread.sleep(6_000)
            device.findObject(By.text("Artists"))!!.click(); Thread.sleep(5_000)
            device.click(z(400), z(625)); shot("n3-artist", 9_000); up(); shot("n4-artist-2"); device.pressBack(); Thread.sleep(2_000)
        }
        android.util.Log.i("STEP", "done")
    }

    /** A silent FLAC with nothing but constant subframes, with [lyrics] in its tags. */
    private fun flac(seconds: Int, lyrics: String?): ByteArray {
        val rate = 44_100; val block = 4_096; val frames = seconds * rate / block
        val out = java.io.ByteArrayOutputStream()
        fun crc8(b: ByteArray): Int { var c = 0; for (x in b) { c = c xor (x.toInt() and 255); repeat(8) { c = if (c and 128 != 0) (c shl 1 xor 7) and 255 else c shl 1 and 255 } }; return c }
        fun crc16(b: ByteArray): Int { var c = 0; for (x in b) { c = c xor ((x.toInt() and 255) shl 8); repeat(8) { c = if (c and 0x8000 != 0) (c shl 1 xor 0x8005) and 0xFFFF else c shl 1 and 0xFFFF } }; return c }
        fun head(type: Int, last: Boolean, size: Int) { out.write(type or if (last) 128 else 0); out.write(size shr 16); out.write(size shr 8); out.write(size) }
        out.write("fLaC".toByteArray())
        head(0, lyrics == null, 34)
        val total = frames.toLong() * block
        out.write(byteArrayOf(16, 0, 16, 0, 0, 0, 0, 0, 0, 0))
        // 20 bits of rate, 3 of channels - 1, 5 of bits - 1, 36 of samples.
        var bits = (rate.toLong() shl 44) or (0L shl 41) or (15L shl 36) or total
        out.write(ByteBuffer.allocate(8).putLong(bits).array()); out.write(ByteArray(16))
        if (lyrics != null) {
            val field = "SOMIMUSIC_LYRICS=$lyrics".toByteArray()
            val tag = ByteBuffer.allocate(4 + 4 + 4 + 4 + field.size).order(ByteOrder.LITTLE_ENDIAN).putInt(4).put("Somi".toByteArray()).putInt(1).putInt(field.size).put(field).array()
            head(4, true, tag.size); out.write(tag)
        }
        for (n in 0 until frames) {
            val number = when { n < 0x80 -> byteArrayOf(n.toByte()); n < 0x800 -> byteArrayOf((0xC0 or (n shr 6)).toByte(), (0x80 or (n and 63)).toByte()); else -> byteArrayOf((0xE0 or (n shr 12)).toByte(), (0x80 or (n shr 6 and 63)).toByte(), (0x80 or (n and 63)).toByte()) }
            val h = byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0xC9.toByte(), 0x08) + number
            val f = h + byteArrayOf(crc8(h).toByte(), 0, 0, 0)
            val c = crc16(f); out.write(f); out.write(c shr 8); out.write(c)
        }
        return out.toByteArray()
    }

    /** Every line with a time for each of its words. */
    private fun timed(lines: List<Pair<Double, String>>): String = lines.joinToString("\n") { (at, line) ->
        fun stamp(t: Double) = "%02d:%05.2f".format(java.util.Locale.ROOT, (t / 60).toInt(), t % 60)
        val words = line.split(" "); val step = 3.2 / words.size
        "[${stamp(at)}]" + words.withIndex().joinToString(" ") { (i, w) -> "<${stamp(at + i * step)}>$w" }
    }

    private fun cover(kind: Int, c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun sky(vararg colors: Int) { p.shader = LinearGradient(0f, 0f, 0f, 800f, colors, null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 800f, 800f, p); p.shader = null }
        fun glow(x: Float, y: Float, r: Float, color: Int) { p.shader = android.graphics.RadialGradient(x, y, r, intArrayOf(color, color and 0xFFFFFF), null, Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p); p.shader = null }
        when (kind) {
            0 -> { // A low sun over water.
                sky(0xFF0B1626.toInt(), 0xFF27304A.toInt(), 0xFF9C4A22.toInt(), 0xFF2A130B.toInt())
                glow(400f, 430f, 420f, 0xAAFF9A3C.toInt())
                p.color = 0xFFFFD49A.toInt(); c.drawCircle(400f, 400f, 128f, p)
                p.shader = LinearGradient(0f, 470f, 0f, 800f, 0xFF3A1A10.toInt(), 0xFF0A0A10.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 470f, 800f, 800f, p); p.shader = null
                for (i in 0..9) { val w = 250f - i * 17f; p.color = 0xFFFFA040.toInt(); p.alpha = 220 - i * 20; c.drawRoundRect(400f - w, 486f + i * 29f, 400f + w, 495f + i * 29f, 6f, 6f, p) }
            }
            1 -> { // Hills in the wind.
                sky(0xFFE9D9B0.toInt(), 0xFFC7C9A4.toInt())
                p.color = 0xFFF7F0DC.toInt(); c.drawCircle(590f, 210f, 84f, p)
                listOf(0xFF7FA79B, 0xFF3F7F7C, 0xFF1C5559, 0xFF0B3138).forEachIndexed { i, color ->
                    val path = android.graphics.Path(); path.moveTo(0f, 800f)
                    for (x in 0..800 step 8) path.lineTo(x.toFloat(), 390f + i * 95f + (sin(x / (150f - i * 12f) + i * 1.9f) * (46f - i * 5f)))
                    path.lineTo(800f, 800f); path.close(); p.color = color.toInt(); c.drawPath(path, p)
                }
            }
            else -> { // Windows at night.
                sky(0xFF2A1240.toInt(), 0xFF7A2C5E.toInt(), 0xFFF2856B.toInt())
                val heights = intArrayOf(330, 470, 270, 420, 540, 360, 450, 300)
                heights.forEachIndexed { i, h ->
                    p.color = if (i % 2 == 0) 0xFF1B0D2C.toInt() else 0xFF251139.toInt(); c.drawRect(i * 100f, 800f - h, i * 100f + 100f, 800f, p)
                    for (row in 0 until h / 62) for (col in 0..1) { val lit = (i * 7 + row * 5 + col * 3) % 4 != 0; p.color = if (lit) 0xFFFFC46B.toInt() else 0xFF3A2350.toInt(); val x = i * 100f + 20f + col * 36f; val y = 800f - h + 24f + row * 62f; c.drawRoundRect(x, y, x + 24f, y + 32f, 4f, 4f, p) }
                }
            }
        }
    }

    private fun tone(name: String, artist: String, kind: Int, seconds: Int = 214): Song {
        val words = if (kind != 0) null else timed(listOf(
            2.0 to "Amber lights on the river wall", 6.0 to "Counting the hours, one and all", 10.0 to "The road hums low", 14.0 to "And every window glows",
            18.0 to "Drive until the morning shows", 22.0 to "What the night already knows", 26.0 to "Keep the engine soft and slow", 30.0 to "There is nowhere else to go",
            34.0 to "Hold the wheel and hold the tune", 38.0 to "Under half a city moon", 42.0 to "The road hums low", 46.0 to "And every window glows"))
        val file = File(context.filesDir, "$name.flac").apply { writeBytes(flac(seconds, words)) }
        if (kind < 0) return Song("file://${file.path}", name, artist, null, "3:34", localUri = "file://${file.path}")
        val art = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888); val canvas = Canvas(art); cover(kind % 3, canvas)
        if (kind >= 3) canvas.drawColor(if (kind < 6) 0xFF2F9E8F.toInt() else 0xFF7A5CE0.toInt(), android.graphics.PorterDuff.Mode.OVERLAY)
        val cover = File(context.filesDir, "$name.png").apply { outputStream().use { art.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val uri = "file://${file.path}"
        return Song(uri, name, artist, "file://${cover.path}", "%d:%02d".format(seconds / 60, seconds % 60), localUri = uri)
    }
}
