package com.mahmoud.somimusic.data.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.LocaleManagerCompat
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import com.mahmoud.somimusic.data.LocaleTags
import java.util.Locale

/**
 * Which of its two languages the app is in, English or German, and what becomes of
 * a phone that is in neither.
 *
 * There Android would find the words by itself, but go on writing the numbers and
 * dates, and laying the page out, the way the phone's language does. So the app as a
 * whole is set to the next of the phone's languages that it knows, or to English,
 * for as long as the phone's own isn't one of the two.
 */
object AppLanguages {
    private const val PREFS = "app_language"
    private const val STAND_IN = "stand_in"

    /** The one YouTube is to answer in: what the app is in right now. */
    fun current(): String =
        LocaleTags.spoken((AppCompatDelegate.getApplicationLocales()[0] ?: Locale.getDefault()).toLanguageTag())

    /** The language picked for the app, or nothing when it goes by the phone. */
    fun chosen(context: Context): String = own()?.takeIf { it != standIn(context) }.orEmpty()

    /** [tag] from now on, or the phone's own again when it is empty. */
    fun choose(context: Context, tag: String) {
        set(context, tag.ifEmpty { null }, standingIn = false)
        if (tag.isEmpty()) settle(context)
    }

    /** Called as the app comes on screen, once Android has said what it is set to. */
    fun settle(context: Context) {
        val phone = LocaleManagerCompat.getSystemLocales(context)
        val standIn = standIn(context)
        val next = settled(own(), standIn, List(phone.size()) { phone[it]?.language.orEmpty() })
        if (next.language != own() || next.standingIn != (standIn != null)) set(context, next.language, next.standingIn)
    }

    internal data class Setting(val language: String?, val standingIn: Boolean)

    /**
     * What the app should be set to.
     *
     * @param own what it is set to now, null when it goes by the phone
     * @param standIn what it was last set to here, rather than by the listener
     * @param phone the phone's languages, the preferred one first
     */
    internal fun settled(own: String?, standIn: String?, phone: List<String>): Setting = when {
        own in LocaleTags.WRITTEN_IN && own != standIn -> Setting(own, standingIn = false)
        phone.firstOrNull() in LocaleTags.WRITTEN_IN -> Setting(null, standingIn = false)
        else -> Setting(phone.firstOrNull { it in LocaleTags.WRITTEN_IN } ?: LocaleTags.WRITTEN_IN.first(), standingIn = true)
    }

    private fun own(): String? = AppCompatDelegate.getApplicationLocales()[0]?.language

    private fun standIn(context: Context): String? = prefs(context).getString(STAND_IN, null)

    private fun set(context: Context, language: String?, standingIn: Boolean) {
        prefs(context).edit { putString(STAND_IN, language.takeIf { standingIn }) }
        if (language == own()) return
        AppCompatDelegate.setApplicationLocales(
            language?.let(LocaleListCompat::forLanguageTags) ?: LocaleListCompat.getEmptyLocaleList(),
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
