package com.mahmoud.somimusic.data.discord

import com.mahmoud.somimusic.BuildConfig

/**
 * The application that a presence belongs to at Discord.
 *
 * Discord names it in some places, shows its icon when a song has no cover, and
 * lets an activity have buttons only if it belongs to one. Registering one takes
 * a Discord account; its id is no secret, and goes into DISCORD_APPLICATION_ID.
 */
object DiscordApplication {
    /** SomiMusic's own, or null while nobody has registered one. */
    val own: String? = BuildConfig.DISCORD_APPLICATION_ID.ifBlank { null }

    /**
     * The one that covers are handed to Discord through, which takes some
     * application and shows nobody which. Without our own that is BitChord's.
     */
    val forCovers: String = own ?: "1543679166967193620"
}
