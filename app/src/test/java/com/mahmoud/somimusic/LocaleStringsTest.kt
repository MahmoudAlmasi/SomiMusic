package com.mahmoud.somimusic

import com.mahmoud.somimusic.ui.components.SUPPORTED_LANGUAGES
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every language the app offers must translate every key in values/strings.xml. A missing key
 * doesn't crash, it silently falls back to English mid-screen, so this catches it at test time.
 */
@RunWith(Parameterized::class)
class LocaleStringsTest(private val tag: String) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun locales(): List<String> = SUPPORTED_LANGUAGES.map { it.tag }.filter { it.isNotEmpty() && it != "en" }

        private val resDir: File by lazy {
            val projectRoot = File(".").canonicalFile
            if (File(projectRoot, "app/src/main/res").exists()) {
                File(projectRoot, "app/src/main/res")
            } else {
                File(projectRoot, "src/main/res")
            }
        }

        private fun parse(file: File): Document =
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)

        /** Keys that need translating: `translatable="false"` entries are excluded. */
        private fun translatableKeys(doc: Document): Set<String> {
            val keys = mutableSetOf<String>()
            for (tagName in listOf("string", "plurals", "string-array")) {
                val nodes = doc.getElementsByTagName(tagName)
                for (i in 0 until nodes.length) {
                    val element = nodes.item(i) as Element
                    if (element.getAttribute("translatable") == "false") continue
                    val name = element.getAttribute("name")
                    if (name.isNotEmpty()) keys.add(name)
                }
            }
            return keys
        }

        private val baseKeys: Set<String> by lazy {
            translatableKeys(parse(File(resDir, "values/strings.xml")))
        }

        /** Every translatable entry's name and the blanks in it, such as `%1$s`. */
        private fun blanks(doc: Document): Map<String, Set<String>> {
            val blank = Regex("""%\d+\$[a-z]""")
            return entries(doc).filter { it.getAttribute("translatable") != "false" }
                .associate { it.getAttribute("name") to blank.findAll(it.textContent).map { found -> found.value }.toSet() }
        }

        private fun entries(doc: Document): List<Element> {
            val nodes = doc.documentElement.childNodes
            return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
        }

        /**
         * App language tags are BCP-47 (`zh-CN` / `zh-TW`) while Android
         * resource directories use `-r` regions (`values-zh`, `values-zh-rTW`).
         * Mirrors what Android resolves at runtime: Simplified is the bare
         * `zh` catalogue, Traditional is `zh-rTW`.
         */
        internal fun tagToQualifier(tag: String): String = when (tag) {
            "zh-CN" -> "zh"
            "zh-TW" -> "zh-rTW"
            else -> tag
        }
    }

    @Test
    fun strings_containsAllBaseKeys() {
        val qualifier = tagToQualifier(tag)
        val localeFile = File(resDir, "values-$qualifier/strings.xml")
        assertTrue("values-$qualifier/strings.xml must exist (for language tag $tag)", localeFile.exists())

        val missingKeys = baseKeys - translatableKeys(parse(localeFile))
        assertTrue(
            "values-$qualifier/strings.xml (language $tag) is missing ${missingKeys.size} keys from values/strings.xml: $missingKeys",
            missingKeys.isEmpty(),
        )
    }

    /** What the app fills in has to be there to be filled in, wherever in the sentence the language puts it. */
    @Test
    fun strings_haveTheSameBlanksAsTheBase() {
        val base = blanks(parse(File(resDir, "values/strings.xml")))
        val different = blanks(parse(File(resDir, "values-${tagToQualifier(tag)}/strings.xml")))
            .filter { (name, blanks) -> base[name] != null && base[name] != blanks }
        assertTrue("$tag fills in something else than English in $different", different.isEmpty())
    }

    /**
     * A string that a careless edit put inside another one is still good XML, and is
     * then missing from the app without a word about why.
     */
    @Test
    fun strings_areNotInsideOneAnother() {
        for (folder in listOf("values", "values-${tagToQualifier(tag)}")) {
            val swallowed = entries(parse(File(resDir, "$folder/strings.xml"))).flatMap { entry ->
                listOf("string", "plurals", "string-array").flatMap { kind ->
                    val inside = entry.getElementsByTagName(kind)
                    (0 until inside.length).map { (inside.item(it) as Element).getAttribute("name") }
                }
            }
            assertTrue("$folder/strings.xml has entries inside others: $swallowed", swallowed.isEmpty())
        }
    }
}
