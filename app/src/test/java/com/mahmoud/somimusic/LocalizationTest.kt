package com.mahmoud.somimusic

import com.mahmoud.somimusic.data.LocaleTags
import com.mahmoud.somimusic.data.settings.AppLanguages.Setting
import com.mahmoud.somimusic.data.settings.AppLanguages.settled
import com.mahmoud.somimusic.ui.components.SUPPORTED_LANGUAGES
import com.mahmoud.somimusic.ui.components.languageDisplayNameRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationTest {

    @Test
    fun supportedLanguages_areEnglishGermanAndSystemDefault() {
        assertEquals(listOf("", "en", "de"), SUPPORTED_LANGUAGES.map { it.tag })
        assertEquals(LocaleTags.WRITTEN_IN, SUPPORTED_LANGUAGES.map { it.tag }.filter { it.isNotEmpty() })
        assertEquals(R.string.system_default, languageDisplayNameRes(""))
        assertEquals(R.string.english, languageDisplayNameRes("en"))
        assertEquals(R.string.german, languageDisplayNameRes("de"))
        assertEquals(R.string.system_default, languageDisplayNameRes("fr"))
    }

    @Test
    fun aPhoneInOneOfTheTwoLanguagesIsFollowed() {
        val byThePhone = Setting(null, standingIn = false)
        assertEquals(byThePhone, settled(own = null, standingIn = false, phone = listOf("de", "fa")))
        // Android takes the first of the phone's languages that the app has.
        assertEquals(byThePhone, settled(own = null, standingIn = false, phone = listOf("fa", "en")))
        assertEquals(byThePhone, settled(own = "fa", standingIn = false, phone = listOf("fa", "de")))
    }

    @Test
    fun aPhoneInAThirdLanguageGetsEnglishForAsLongAsItIsInIt() {
        val english = Setting("en", standingIn = true)
        assertEquals(english, settled(own = null, standingIn = false, phone = listOf("fa")))
        assertEquals(english, settled(own = "fa", standingIn = false, phone = listOf("fa", "tr")))
        assertEquals(english, settled(own = "en", standingIn = true, phone = listOf("fa")))
        assertEquals(Setting(null, standingIn = false), settled(own = "en", standingIn = true, phone = listOf("de")))
    }

    @Test
    fun aLanguagePickedByHandStays() {
        assertEquals(Setting("de", standingIn = false), settled(own = "de", standingIn = false, phone = listOf("fa")))
        assertEquals(Setting("en", standingIn = false), settled(own = "en", standingIn = false, phone = listOf("de")))
        // Picked in Android's own settings, where this app isn't asked.
        assertEquals(Setting("de", standingIn = false), settled(own = "de", standingIn = true, phone = listOf("fa")))
    }

    @Test
    fun whateverThePhoneSpeaksYouTubeIsAskedInOneOfTheTwo() {
        assertEquals("de", LocaleTags.spoken("de-AT"))
        assertEquals("en", LocaleTags.spoken("en-GB"))
        assertEquals("en", LocaleTags.spoken("fa-IR"))
        assertEquals("en", LocaleTags.spoken(null))
    }

    @Test
    fun localesConfig_matchesSupportedLanguages() {
        val projectRoot = File(".").canonicalFile
        val resDir = if (File(projectRoot, "app/src/main/res").exists()) {
            File(projectRoot, "app/src/main/res")
        } else {
            File(projectRoot, "src/main/res")
        }
        val localesConfigFile = File(resDir, "xml/locales_config.xml")
        assertTrue("locales_config.xml must exist", localesConfigFile.exists())

        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(localesConfigFile)
        val localeNodes = doc.getElementsByTagName("locale")

        val configuredLocales = mutableListOf<String>()
        for (i in 0 until localeNodes.length) {
            val node = localeNodes.item(i)
            val name = node.attributes.getNamedItem("android:name")?.nodeValue
            if (name != null) configuredLocales.add(name)
        }

        assertEquals(SUPPORTED_LANGUAGES.map { it.tag }.filter { it.isNotEmpty() }, configuredLocales)
        val translated = resDir.listFiles().orEmpty().filter { File(it, "strings.xml").exists() }.map { it.name }.sorted()
        assertEquals(listOf("values", "values-de"), translated)
    }
}
