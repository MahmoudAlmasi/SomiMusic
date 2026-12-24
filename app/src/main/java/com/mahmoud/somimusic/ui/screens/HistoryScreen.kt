package com.mahmoud.somimusic.ui.screens

import com.mahmoud.somimusic.R

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mahmoud.somimusic.data.model.Song
import com.mahmoud.somimusic.data.model.UiState
import com.mahmoud.somimusic.data.model.playingRowMatcher
import com.mahmoud.somimusic.ui.components.MessageState
import com.mahmoud.somimusic.ui.components.ROW_DIVIDER_INSET
import com.mahmoud.somimusic.ui.components.SongRow
import com.mahmoud.somimusic.ui.components.songListSkeleton
import com.mahmoud.somimusic.ui.components.TITLE_BESIDE_BACK
import com.mahmoud.somimusic.ui.components.TITLE_BESIDE_ACTIONS
import com.mahmoud.somimusic.ui.components.PageTitle
import com.mahmoud.somimusic.ui.components.SignInBanner
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect

/**
 * What the account has been listening to, most recent first.
 *
 * A plain list rather than a page with a header: no single cover stands for a
 * history, and borrowing one — the newest track's, say — would claim the page
 * belonged to it.
 *
 * Tapping a row plays it with the rest of the history behind it, so the list
 * doubles as a queue that has already been approved once. That is the useful
 * reading of a history: not a receipt, but everything worth playing again.
 */
@Composable
fun HistoryScreen(
    state: UiState<List<Song>>,
    signedIn: Boolean,
    listState: LazyListState,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    contentPadding: PaddingValues,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // Opened with nobody signed in, and now somebody is.
    val openedSignedOut = remember { !signedIn }
    LaunchedEffect(signedIn) { if (signedIn && openedSignedOut) onRetry() }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "title") {
            PageTitle(stringResource(R.string.history), start = TITLE_BESIDE_BACK, end = TITLE_BESIDE_ACTIONS)
        }
        if (!signedIn) {
            item(key = "sign-in") { SignInBanner(onSignIn = onSignIn) }
            item(key = "history:signed-out") { MessageState(stringResource(R.string.history_sign_in_required)) }
            return@LazyColumn
        }
        when (state) {
            is UiState.Loading -> songListSkeleton(count = 10, keyPrefix = "skeleton:history")

            is UiState.Error -> item(key = "history:message") {
                MessageState(
                    message = state.message,
                    actionLabel = stringResource(R.string.try_again),
                    onAction = onRetry,
                )
            }

            is UiState.Success -> {
                val songs = state.data
                val isCurrentRow = playingRowMatcher(songs, currentSong)
                // The videoId alone is not a key here: the feed is deduplicated
                // on it, but a list keyed on something that could repeat is one
                // bad response away from a crash. The index makes it total.
                itemsIndexed(songs) { index, song ->
                    SongRow(
                        song = song,
                        onClick = { onSongClick(songs, index) },
                        onLongPress = { onSongLongPress(song) },
                        onSwipeToQueue = { onSongSwipe(song) },
                        isCurrent = isCurrentRow(song),
                        isPlaying = isCurrentRow(song) && isPlaying,
                        searchPlayingStyle = true,
                    )
                    if (index < songs.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }
    }
}

/** Keyed on both, for the reason given at the call site. */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexed(
    songs: List<Song>,
    row: @Composable (Int, Song) -> Unit,
) = items(
    count = songs.size,
    key = { "${songs[it].videoId}:$it" },
) { index -> row(index, songs[index]) }
