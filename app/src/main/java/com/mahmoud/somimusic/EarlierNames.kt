package com.mahmoud.somimusic

import android.content.Context
import com.mahmoud.somimusic.auth.EncryptedPrefs
import java.io.File

/**
 * Until version 2, SomiMusic kept its settings, playlists and sign-ins under the
 * name of the app it grew out of. An update over such an install, or a phone
 * restored from one, finds them again through this.
 *
 * It has to run before anything opens a preference file: Android keeps an open
 * one in memory, and would write that over the file renamed underneath it.
 */
internal object EarlierNames {

    private const val OLD = "bitchord_"
    private const val NEW = "somimusic_"

    /** Encrypted, each under its own file's name: read and written anew, not renamed. */
    private val SECRETS = setOf("auth", "sources")

    /** Whose feature has gone, or which are good for one party only. */
    private val GONE = setOf("tester", "tester_secure", "addon_auth", "addon_auth_secure", "party_secret", "party_secret_plain")

    /** The files of [found] to rename, and those to delete. The rest are [SECRETS], or nothing of ours. */
    internal class Plan(val rename: Map<String, String>, val delete: List<String>, val secrets: Set<String>)

    internal fun plan(found: List<String>): Plan {
        val old = found.filter { it.startsWith(OLD) && it.endsWith(".xml") }
        fun String.bare() = removePrefix(OLD).removeSuffix(".xml")
        val secrets = SECRETS.filterTo(mutableSetOf()) { secret -> old.any { it.bare().removeSuffix("_plain") == secret } }
        val plain = old.filter { it.bare().removeSuffix("_plain") !in SECRETS }
        val (gone, kept) = plain.partition { it.bare() in GONE }
        return Plan(
            rename = kept.associateWith { NEW + it.removePrefix(OLD) },
            delete = gone,
            secrets = secrets,
        )
    }

    fun bringAlong(context: Context) {
        val folder = File(context.applicationInfo.dataDir, "shared_prefs")
        val plan = plan(folder.list()?.toList().orEmpty())
        for (secret in plan.secrets) EncryptedPrefs.move(context, OLD + secret, NEW + secret)
        for ((from, to) in plan.rename) {
            val target = File(folder, to)
            if (!target.exists()) File(folder, from).renameTo(target)
        }
        for (name in plan.delete) File(folder, name).delete()
    }
}
