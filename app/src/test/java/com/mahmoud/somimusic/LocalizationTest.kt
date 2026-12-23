package com.mahmoud.somimusic

import com.mahmoud.somimusic.ui.components.SUPPORTED_LANGUAGES
import com.mahmoud.somimusic.ui.components.languageDisplayNameRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationTest {

    @Test
    fun supportedLanguages_areEnglishGermanPersianAndSystemDefault() {
        assertEquals(listOf("", "en", "de", "fa"), SUPPORTED_LANGUAGES.map { it.tag })
        assertEquals(R.string.system_default, languageDisplayNameRes(""))
        assertEquals(R.string.english, languageDisplayNameRes("en"))
        assertEquals(R.string.german, languageDisplayNameRes("de"))
        assertEquals(R.string.system_default, languageDisplayNameRes("fr"))
    }

    @Test
    fun supportedLanguages_containsPersian() {
        val faLanguage = SUPPORTED_LANGUAGES.firstOrNull { it.tag == "fa" }
        assertNotNull("Persian language must be in SUPPORTED_LANGUAGES", faLanguage)
        assertEquals(R.string.persian, faLanguage?.nameRes)
        assertEquals(R.string.persian, languageDisplayNameRes("fa"))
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

        assertTrue("locales_config.xml must include 'fa'", configuredLocales.contains("fa"))

        for (lang in SUPPORTED_LANGUAGES.filter { it.tag.isNotEmpty() }) {
            assertTrue(
                "locales_config.xml must include '${lang.tag}'",
                configuredLocales.contains(lang.tag),
            )
        }
        assertEquals(listOf("en", "de", "fa"), configuredLocales)
    }
}
