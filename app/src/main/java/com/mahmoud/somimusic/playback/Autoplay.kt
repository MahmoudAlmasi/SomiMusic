package com.mahmoud.somimusic.playback

import com.mahmoud.somimusic.data.YtMusicRepository
import com.mahmoud.somimusic.data.listentogether.ListenTogether
import com.mahmoud.somimusic.data.model.PlaybackSourceType
import com.mahmoud.somimusic.data.model.SearchFilter
import com.mahmoud.somimusic.data.model.SearchResult
import com.mahmoud.somimusic.data.model.QueueTier
import com.mahmoud.somimusic.data.model.Song
import com.mahmoud.somimusic.data.sources.SourceRegistry
import com.mahmoud.somimusic.data.sources.TrackMatcher
import com.mahmoud.somimusic.ai.SomiTasteStore
import com.mahmoud.somimusic.data.stats.ArtistFacts
import com.mahmoud.somimusic.playback.QueueCoordinator.asQueueEntry
import kotlinx.coroutines.CancellationException

/** Most AutoPlay-suggested tracks kept queued ahead of the current one at once. */
const val MAX_QUEUED_AUTOPLAY = 10

/**
 * Whether AutoPlay is on for the music this device is playing.
 *
 * In a party it is the party's setting and not this phone's: AutoPlay is shared
 * there, so one member's preference cannot be what decides. [localPreference] is
 * `AppSettings.autoplay` and applies everywhere else.
 *
 * Shared by the playback service and by every surface that draws the toggle,
 * because they went their own ways once and the result was a button that lied:
 * the player read the local preference while the service obeyed the party's, so
 * a listener could sit under "AutoPlay on" getting no suggestions at all, press
 * it, and watch the label stay exactly as it was.
 */
fun autoplayEnabledFor(party: ListenTogether.State, localPreference: Boolean): Boolean =
    if (party.inParty) party.playback.autoplayEnabled else localPreference

/**
 * The one device in a party that tops the queue up, or null if there is none.
 *
 * Everybody runs this over the same membership and gets the same answer, which
 * is what stops five phones appending five different sets of suggestions to one
 * queue. The host supplies while it is connected; otherwise the lowest member id
 * takes over, chosen for being stable rather than for meaning anything.
 *
 * Except in a party locked to its host, where there is no stand-in. The server
 * refuses a `queueAdd` from a listener outright — `host_only`, whatever the
 * listener believes it is doing — so electing one produced a control that was
 * always refused, an error on that listener's phone and suggestions for nobody.
 * Returning null instead lets AutoPlay wait for the host, which is what the
 * party's own policy already says should happen.
 */
fun autoplaySupplierId(party: ListenTogether.State): String? {
    if (!party.inParty) return null
    val host = party.members.firstOrNull { it.isHost && it.connected }?.memberId
    if (party.hostOnlyControl) return host
    return host ?: party.members.asSequence()
        .filter { it.connected }
        .minByOrNull { it.memberId }
        ?.memberId
}

/**
 * Whether AutoPlay should forget its last seed and try the current track again.
 *
 * A completed load normally leaves its seed behind to de-duplicate the several
 * player callbacks caused by one queue edit. If that edit leaves the current
 * track with nothing after it, however, the seed is no longer useful: keeping
 * it would make an enabled AutoPlay queue stay empty forever.
 */
fun autoplayQueueNeedsRefresh(
    enabled: Boolean,
    repeatAll: Boolean,
    currentIndex: Int,
    itemCount: Int,
    loadInProgress: Boolean,
): Boolean = enabled &&
    !repeatAll &&
    !loadInProgress &&
    currentIndex >= 0 &&
    currentIndex == itemCount - 1

/**
 * Finds the YouTube id that should seed AutoPlay for a song. Module tracks do not
 * carry YouTube ids, so they are matched on YouTube before the radio request.
 */
suspend fun youtubeSeedFor(song: Song): String? {
    if (SourceRegistry.parseTrackKey(song.videoId) == null) return song.videoId
    val target = TrackMatcher.targetOf(song)
    val query = TrackMatcher.queries(target).firstOrNull() ?: return null
    return YtMusicRepository.search(query, SearchFilter.SONGS)
        .getOrNull()
        ?.filterIsInstance<SearchResult.Track>()
        ?.map { it.song }
        ?.let { TrackMatcher.best(it, target) }
        ?.videoId
}

/**
 * Loads, de-duplicates and resolves one AutoPlay batch. The playback service is
 * the only caller for the AutoPlay toggle; the player UI's explicit radio start
 * uses this same helper for its initial station batch.
 */
suspend fun loadAutoplayTracks(
    existing: List<Song>,
    seedSong: Song,
    limit: Int = MAX_QUEUED_AUTOPLAY,
    tasteStore: SomiTasteStore? = null,
    currentBpm: Float? = null,
    currentEnergy: Float? = null,
    trackFeatures: (String) -> Pair<Float?, Float?> = { null to null },
): Result<List<Song>> {
    val seed = youtubeSeedFor(seedSong) ?: return Result.success(emptyList())
    // A video from youtube.com goes on with what YouTube puts beside it. YouTube Music
    // has a station for a talk or a documentary too, but only of what is popular.
    if (seedSong.playbackSourceType == PlaybackSourceType.YOUTUBE) {
        val beside = YtMusicRepository.relatedVideos(seed).getOrNull().orEmpty()
        val next = QueueBuilder.extend(existing, beside, limit, preferVideos = true)
        if (next.isNotEmpty()) {
            MusicOnlyPlayback.keep(next.map { it.videoId })
            return Result.success(next.playingOnFrom(seedSong))
        }
    }
    // A music video plays on with music videos, as YouTube Music does — unless
    // they would only be converted again, when the station's songs are the answer.
    val videos = seedSong.isVideo && seed == seedSong.videoId && !MusicOnlyPlayback.isActive()
    val related = YtMusicRepository.radio(seed, preferVideo = videos).getOrElse {
        if (videos) emptyList() else return Result.failure(it)
    }
    // Twice what is asked for when there is a taste to choose by, or ranking
    // could only reorder the first few tracks and never pass one over.
    val pool = if (tasteStore == null) limit else limit * 2
    val extra = QueueBuilder.extend(existing, related, pool, preferVideos = videos)
    if (extra.isEmpty()) return Result.success(emptyList())
    val ranked = tasteStore?.rankCandidates(
        candidates = extra,
        currentTrackId = seedSong.videoId,
        currentBpm = currentBpm,
        currentEnergy = currentEnergy,
        genresForArtist = ArtistFacts::genresFor,
        trackFeatures = trackFeatures,
        limit = limit,
    ) ?: extra

    return Result.success(ranked.playingOnFrom(seedSong))
}

/** These as AutoPlay queues them: under the name of whatever [seed] was played from. */
private fun List<Song>.playingOnFrom(seed: Song): List<Song> = map {
    it.copy(
        radioName = seed.radioName,
        playbackSource = seed.playbackSource,
        playbackSourceType = seed.playbackSourceType,
        playbackSourceId = seed.playbackSourceId,
    ).asQueueEntry(QueueTier.AUTOPLAY)
}
