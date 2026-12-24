package com.mahmoud.somimusic.data.innertube

import com.mahmoud.somimusic.data.model.ArtistRef
import com.mahmoud.somimusic.data.model.PlaybackSourceType
import com.mahmoud.somimusic.data.model.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The shapes of youtube.com's own answers, trimmed to what is read from them. */
class VideoSearchTest {

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private fun video(
        id: String,
        title: String,
        channel: String,
        length: String?,
        views: String = "8.4K views",
        age: String = "1 year ago",
        badge: String? = null,
    ) = """
        { "videoRenderer": {
          "videoId": "$id",
          ${badge?.let { """"badges": [ { "metadataBadgeRenderer": { "style": "$it", "label": "Members only" } } ],""" }.orEmpty()}
          "thumbnail": { "thumbnails": [
            { "url": "https://i.ytimg.com/vi/$id/hq720.jpg?sqp=small", "width": 360, "height": 202 },
            { "url": "https://i.ytimg.com/vi/$id/hq720.jpg?sqp=large", "width": 720, "height": 404 }
          ] },
          "title": { "runs": [ { "text": "$title" } ] },
          "ownerText": { "runs": [ { "text": "$channel", "navigationEndpoint": {
            "browseEndpoint": { "browseId": "UC$id", "canonicalBaseUrl": "/@channel" }
          } } ] },
          ${length?.let { """"lengthText": { "simpleText": "$it" },""" }.orEmpty()}
          "shortViewCountText": { "simpleText": "$views" },
          "publishedTimeText": { "simpleText": "$age" }
        } }"""

    private fun next(token: String) = """
        { "continuationItemRenderer": { "trigger": "CONTINUATION_TRIGGER_ON_ITEM_SHOWN",
          "continuationEndpoint": { "continuationCommand": { "token": "$token" } } } }"""

    private val firstPage = json(
        """
        { "contents": { "twoColumnSearchResultsRenderer": { "primaryContents": { "sectionListRenderer": { "contents": [
          { "itemSectionRenderer": { "contents": [
            ${video("volcano0001", "How a volcano works", "Earth in Slow Motion", "6:40")},
            ${video("livecam0002", "The crater, live", "Earth in Slow Motion", length = null)},
            ${video("evening0003", "An evening at the opera", "Somi Opera - Topic", "2:55:46", "1.2M views", "6 years ago")},
            ${video("members0004", "Before anybody else", "Earth in Slow Motion", "9:59", badge = "BADGE_STYLE_TYPE_MEMBERS_ONLY")},
            ${video("volcano0001", "How a volcano works", "Earth in Slow Motion", "6:40")}
          ] } },
          ${next("page-two")}
        ] } } } } }
        """,
    )

    private fun tracks(page: InnertubeParser.SearchPage) = page.rows.map { it as SearchResult.Track }

    @Test
    fun everyFinishedVideo_isListedOnce() {
        val page = InnertubeParser.parseVideoSearch(firstPage)
        assertEquals(listOf("volcano0001", "evening0003"), tracks(page).map { it.song.videoId })
        assertEquals("page-two", page.continuation)
    }

    @Test
    fun aVideo_keepsItsChannelLengthAndPicture() {
        val (volcano, opera) = tracks(InnertubeParser.parseVideoSearch(firstPage))
        assertTrue(volcano.song.isVideo)
        assertEquals("How a volcano works", volcano.song.title)
        assertEquals("Earth in Slow Motion", volcano.song.artist)
        assertEquals("UCvolcano0001", volcano.song.artistId)
        assertEquals("6:40", volcano.song.durationText)
        assertEquals("https://i.ytimg.com/vi/volcano0001/hq720.jpg?sqp=large", volcano.song.thumbnailUrl)
        assertEquals("8.4K views · 1 year ago", volcano.note)
        // The channel YouTube makes for an artist is the artist's.
        assertEquals("Somi Opera", opera.song.artist)
        assertEquals("2:55:46", opera.song.durationText)
    }

    @Test
    fun theNextPage_comesInAnotherEnvelope() {
        val page = InnertubeParser.parseVideoSearch(
            json(
                """
                { "onResponseReceivedCommands": [ { "appendContinuationItemsAction": { "continuationItems": [
                  { "itemSectionRenderer": { "contents": [
                    ${video("vulkan00004", "Wie ein Vulkan entsteht", "Erde in Zeitlupe", "10:00:00", "108.500 Aufrufe", "vor 7 Jahren")}
                  ] } },
                  ${next("page-three")}
                ] } } ] }
                """,
            ),
        )
        assertEquals("108.500 Aufrufe · vor 7 Jahren", tracks(page).single().note)
        assertEquals("page-three", page.continuation)
    }

    private fun related(
        id: String,
        badge: String,
        type: String = "LOCKUP_CONTENT_TYPE_VIDEO",
        channel: String? = "Earth in Slow Motion",
        under: String = "",
    ) = """
        { "lockupViewModel": {
          "contentId": "$id", "contentType": "$type",
          "contentImage": { "thumbnailViewModel": {
            "image": { "sources": [ { "url": "https://i.ytimg.com/vi/$id/hqdefault.jpg", "width": 336, "height": 188 } ] },
            "overlays": [ { "thumbnailBottomOverlayViewModel": { "badges": [
              { "thumbnailBadgeViewModel": { "text": "$badge", "badgeStyle": "THUMBNAIL_OVERLAY_BADGE_STYLE_DEFAULT" } }
            ] } } ]
          } },
          "metadata": { "lockupMetadataViewModel": {
            "title": { "content": "Lava, up close" },
            "image": { "decoratedAvatarViewModel": { "rendererContext": { "commandContext": { "onTap": {
              "innertubeCommand": { "browseEndpoint": { "browseId": "UCearth" } }
            } } } } },
            "metadata": { "contentMetadataViewModel": { "metadataRows": [
              ${channel?.let { """{ "metadataParts": [ { "text": { "content": "$it" } } ] },""" }.orEmpty()}
              { "metadataParts": [ { "text": { "content": "1M views" } }, { "text": { "content": "2 years ago" } } ] }
              $under
            ] } }
          } }
        } }"""

    @Test
    fun whatPlaysAfterAVideo_isTheVideosBesideIt() {
        val songs = InnertubeParser.parseRelatedVideos(
            json(
                """
                { "contents": { "twoColumnWatchNextResults": {
                  "results": { "results": { "contents": [ ${video("mainpart001", "Not beside it", "Earth", "1:00")} ] } },
                  "secondaryResults": { "secondaryResults": { "results": [
                    ${related("lava0000005", "12:34")},
                    ${related("livelava006", "LIVE")},
                    ${related("PLlava", "24 videos", "LOCKUP_CONTENT_TYPE_PLAYLIST")},
                    ${video("oldstyle007", "An older row", "Earth", "3:05").replace("videoRenderer", "compactVideoRenderer")}
                  ] } }
                } } }
                """,
            ),
        )
        assertEquals(listOf("lava0000005", "oldstyle007"), songs.map { it.videoId })
        val lava = songs.first()
        assertEquals("Lava, up close", lava.title)
        assertEquals("Earth in Slow Motion", lava.artist)
        assertEquals("UCearth", lava.artistId)
        assertEquals("12:34", lava.durationText)
        assertTrue(lava.isVideo)
        // Which is how playing on from it asks YouTube again, and not YouTube Music.
        assertEquals(PlaybackSourceType.YOUTUBE, lava.playbackSourceType)
    }

    @Test
    fun aChannel_isThePageOfWhatItUploaded() {
        val page = InnertubeParser.parseChannel(
            "UCearth",
            json(
                """
                { "contents": { "twoColumnBrowseResultsRenderer": { "tabs": [
                    { "tabRenderer": { "title": "Home" } },
                    { "tabRenderer": { "title": "Videos", "selected": true, "content": { "richGridRenderer": { "contents": [
                      { "richItemRenderer": { "content": ${related("newest00001", "12:34", channel = null)} } },
                      { "richItemRenderer": { "content": ${related("onair000002", "LIVE", channel = null)} } },
                      { "richItemRenderer": { "content": ${related("members0003", "8:15", channel = null, under = """, { "badges": [ { "badgeViewModel": { "badgeText": "Members only", "badgeStyle": "BADGE_MEMBERS_ONLY" } } ] }""")} } },
                      { "richItemRenderer": { "content": ${video("oldstyle004", "An older row", "", "3:05").replace(OWNER, "")} } },
                      ${next("older-ones")}
                    ] } } } }
                  ] } },
                  "metadata": { "channelMetadataRenderer": {
                    "title": "Earth in Slow Motion", "description": "Lava, mostly.",
                    "avatar": { "thumbnails": [ { "url": "https://yt3.googleusercontent.com/earth=s900", "width": 900, "height": 900 } ] }
                  } } }
                """,
            ),
        )
        assertEquals("Earth in Slow Motion", page.name)
        assertEquals("Lava, mostly.", page.description)
        assertEquals("https://yt3.googleusercontent.com/earth=s900", page.thumbnailUrl)
        assertEquals("older-ones", page.moreVideos)
        assertEquals(listOf("newest00001", "oldstyle004"), page.videos.map { it.song.videoId })
        assertEquals(listOf("1M views · 2 years ago", "8.4K views · 1 year ago"), page.videos.map { it.note })
        // No row says whose it is, since the page does.
        assertEquals(listOf("Earth in Slow Motion"), page.videos.map { it.song.artist }.distinct())
        assertEquals(listOf<String?>("UCearth"), page.videos.map { it.song.artistId }.distinct())
        assertTrue(page.songs.isEmpty() && page.sections.isEmpty())
    }

    @Test
    fun moreOfAChannel_comesWithoutThePageAroundIt() {
        val page = InnertubeParser.parseChannelVideos(
            ArtistRef("Earth in Slow Motion", "UCearth"),
            json(
                """
                { "onResponseReceivedActions": [ { "appendContinuationItemsAction": { "continuationItems": [
                  { "richItemRenderer": { "content": ${related("older000005", "1:02:03", channel = null)} } }
                ] } } ] }
                """,
            ),
        )
        assertEquals("Earth in Slow Motion", tracks(page).single().song.artist)
        assertEquals("1:02:03", tracks(page).single().song.durationText)
        assertNull(page.continuation)
    }

    @Test
    fun completions_areReadBareOrInsideACall() {
        val answer = """["vulk",[["vulkanausbruch",0,[512]],["wie ein \u201evulkan\u201c entsteht",0],["vulkanausbruch",0]],{"k":1}]"""
        val expected = listOf("vulkanausbruch", "wie ein „vulkan“ entsteht")
        assertEquals(expected, InnertubeParser.parseVideoSuggestions(answer))
        assertEquals(expected, InnertubeParser.parseVideoSuggestions("window.google.ac.h($answer)"))
        assertEquals(emptyList(), InnertubeParser.parseVideoSuggestions("""["vulk",[]]"""))
        assertEquals(emptyList(), InnertubeParser.parseVideoSuggestions("<html>Sorry</html>"))
    }

    @Test
    fun aLinkedVideo_isDescribedByItsOwnCard() {
        val song = InnertubeParser.parseOEmbed(
            "volcano0001",
            json(
                """{ "title": "How a volcano works", "author_name": "Earth in Slow Motion", "type": "video",
                     "thumbnail_url": "https://i.ytimg.com/vi/volcano0001/hqdefault.jpg" }""",
            ),
        )
        assertEquals("How a volcano works", song?.title)
        assertEquals("Earth in Slow Motion", song?.artist)
        assertEquals(true, song?.isVideo)
        assertNull(InnertubeParser.parseOEmbed("volcano0001", json("""{ "type": "video" }""")))
    }

    @Test
    fun aGermanSongRow_isCreditedToItsArtist() {
        fun row(subtitle: String) = """
            { "musicResponsiveListItemRenderer": {
              "flexColumns": [ ${column("Ein Lied")}, ${column(subtitle)} ],
              "playlistItemData": { "videoId": "$subtitle" }
            } }"""
        val rows = listOf(
            "Titel • Somi Orchester • 3:45 • 12\u00a0Mio. Wiedergaben",
            "1,2\u00a0Mrd. Aufrufe • Somi Orchester • 3:45",
        )
        val songs = InnertubeParser.parseSearchSongs(json("""{ "contents": [ ${rows.joinToString(",", transform = ::row)} ] }"""))
        assertEquals(listOf("Somi Orchester", "Somi Orchester"), songs.map { it.artist })
    }

    @Test
    fun aConcertOfTwoHours_hasALengthToo() {
        fun row(length: String) = """
            { "musicResponsiveListItemRenderer": {
              "flexColumns": [ ${column("The whole evening")}, ${column("$length • Somi Orchestra • 105M views • $length")} ],
              "playlistItemData": { "videoId": "$length" }
            } }"""
        val lengths = listOf("58:25", "1:58:25", "10:00:00")
        val songs = InnertubeParser.parseSearchSongs(json("""{ "contents": [ ${lengths.joinToString(",", transform = ::row)} ] }"""))
        assertEquals(lengths, songs.map { it.durationText })
        // Nor is it taken for the name of whoever played it.
        assertEquals(listOf("Somi Orchestra"), songs.map { it.artist }.distinct())
    }

    private companion object {
        /** The part of [video] that names its channel, which a channel's own page leaves out. */
        val OWNER = Regex(""""ownerText": \{.*?\} \} \] \},\s*(?="lengthText")""", RegexOption.DOT_MATCHES_ALL)
    }

    private fun column(text: String) =
        """{ "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [ { "text": "$text" } ] } } }"""
}
