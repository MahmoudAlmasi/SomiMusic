package com.mahmoud.somimusic

import com.mahmoud.somimusic.data.AppUpdateChecker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateAssetSelectionTest {

    private val release = Json.parseToJsonElement(
        """
        {"assets":[
          {"name":"SomiMusic-v1.9.1.apk","browser_download_url":"https://x/universal","state":"uploaded","digest":"sha256:${"a".repeat(64)}","size":100},
          {"name":"SomiMusic-v1.9.1_arm64-v8a.apk","browser_download_url":"https://x/arm64","state":"uploaded","digest":"sha256:${"b".repeat(64)}","size":70},
          {"name":"SomiMusic-v1.9.1_armeabi-v7a.apk","browser_download_url":"https://x/arm","state":"uploaded","digest":"sha256:${"c".repeat(64)}","size":60},
          {"name":"SomiMusicTV-v1.9.1.apk","browser_download_url":"https://x/tv","state":"uploaded","digest":"sha256:${"d".repeat(64)}","size":90}
        ]}
        """.trimIndent(),
    ).jsonObject

    @Test
    fun `the device ABI split wins over the universal APK`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a", "armeabi-v7a"), "SomiMusic-")
        assertEquals("SomiMusic-v1.9.1_arm64-v8a.apk", asset?.name)
        assertEquals("https://x/arm64", asset?.url)
        assertEquals("b".repeat(64), asset?.sha256)
        assertEquals(70L, asset?.size)
    }

    @Test
    fun `the universal APK is the fallback when no ABI matches`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("x86_64"), "SomiMusic-")
        assertEquals("SomiMusic-v1.9.1.apk", asset?.name)
    }

    @Test
    fun `a 32-bit phone gets the one APK a release has`() {
        val release = releases(listOf("SHA256SUMS.txt", "SomiMusic-v2.0.0.apk")).first().jsonObject
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("armeabi-v7a", "armeabi"), "SomiMusic-")
        assertEquals("SomiMusic-v2.0.0.apk", asset?.name)
    }

    @Test
    fun `the TV APK is never selected by the phone prefix`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a"), "SomiMusic-")
        assertEquals("SomiMusic-v1.9.1_arm64-v8a.apk", asset?.name)
        assertNull(AppUpdateChecker.selectUpdateApk(release, emptyList(), "NoSuchPrefix-"))
    }

    @Test
    fun `a different or unreadable package is refused, never thrown`() {
        assertEquals(true, AppUpdateChecker.isExpectedPackage("com.mahmoud.somimusic", "com.mahmoud.somimusic"))
        // A dev build offered the release APK.
        assertEquals(false, AppUpdateChecker.isExpectedPackage("com.mahmoud.somimusic", "com.mahmoud.somimusic.dev"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage(null, "com.mahmoud.somimusic"))
    }

    private fun apk(name: String) =
        """{"name":"$name","browser_download_url":"https://x/$name","state":"uploaded"}"""

    private fun releases(vararg assetNames: List<String>) = Json.parseToJsonElement(
        assetNames.joinToString(",", "[", "]") { names -> """{"assets":[${names.joinToString(",") { apk(it) }}]}""" },
    ).jsonArray

    @Test
    fun `TV skips a newer release that has no TV APK`() {
        val update = AppUpdateChecker.findTvUpdate(
            releases(listOf("SomiMusic-v1.12.apk"), listOf("SomiMusic-v1.11.apk", "SomiMusicTV-v1.11.apk")),
            listOf("arm64-v8a"),
            "SomiMusicTV-",
        )
        assertEquals("1.11", update?.version)
        assertEquals("SomiMusicTV-v1.11.apk", update?.asset?.name)
    }

    @Test
    fun `TV version comes from the file name, not the release order`() {
        val update = AppUpdateChecker.findTvUpdate(
            releases(listOf("SomiMusicTV-v1.9.apk"), listOf("SomiMusicTV-v1.10.1_arm64-v8a.apk")),
            listOf("arm64-v8a"),
            "SomiMusicTV-",
        )
        assertEquals("1.10.1", update?.version)
    }

    @Test
    fun `TV has nothing to offer when no release has a TV APK`() {
        assertNull(AppUpdateChecker.findTvUpdate(releases(listOf("SomiMusic-v1.12.apk")), emptyList(), "SomiMusicTV-"))
    }
}
