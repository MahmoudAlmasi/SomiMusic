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
 * There Android would fill in the English words by itself, but go on writing the
 * numbers and dates, and laying the page out, the way the phone's language does. So
 * the app is set to English as a whole, until the phone knows one of the two.
 */
object AppLanguages {
    private const val PREFS = "app_language"
    private const val STANDING_IN = "standing_in"

    /** The one YouTube is to answer in: what the app is in right now. */
    fun current(): String =
        LocaleTags.spoken((AppCompatDelegate.getApplicationLocales()[0] ?: Locale.getDefault()).toLanguageTag())

    /** The language picked for the app, or nothing when it goes by the phone. */
    fun chosen(context: Context): String {
        val own = own() ?: return ""
        return if (own == FALLBACK && isStandingIn(context)) "" else own
    }

    /** [tag] from now on, or the phone's own again when it is empty. */
    fun choose(context: Context, tag: String) = set(context, tag.ifEmpty { null }, standingIn = false)

    /** Called as the app comes on screen, once Android has said what it is set to. */
    fun settle(context: Context) {
        val phone = LocaleManagerCompat.getSystemLocales(context)
        val own = own()
        val standingIn = isStandingIn(context)
        val next = settled(own, standingIn, List(phone.size()) { phone[it]?.language.orEmpty() })
        if (next.language != own || next.standingIn != standingIn) set(context, next.language, next.standingIn)
    }

    internal data class Setting(val language: String?, val standingIn: Boolean)

    /**
     * What the app should be set to.
     *
     * @param own what it is set to now, null when it goes by the phone
     * @param standingIn whether that was decided here rather than by the listener
     * @param phone the phone's languages, the preferred one first
     */
    internal fun settled(own: String?, standingIn: Boolean, phone: List<String>): Setting = when {
        own in LocaleTags.WRITTEN_IN && !(standingIn && own == FALLBACK) -> Setting(own, standingIn = false)
        phone.any { it in LocaleTags.WRITTEN_IN } -> Setting(null, standingIn = false)
        else -> Setting(FALLBACK, standingIn = true)
    }

    private val FALLBACK = LocaleTags.WRITTEN_IN.first()

    private fun own(): String? = AppCompatDelegate.getApplicationLocales()[0]?.language

    private fun isStandingIn(context: Context) = prefs(context).getBoolean(STANDING_IN, false)

    private fun set(context: Context, language: String?, standingIn: Boolean) {
        prefs(context).edit { putBoolean(STANDING_IN, standingIn) }
        if (language == own()) return
        AppCompatDelegate.setApplicationLocales(
            language?.let(LocaleListCompat::forLanguageTags) ?: LocaleListCompat.getEmptyLocaleList(),
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
