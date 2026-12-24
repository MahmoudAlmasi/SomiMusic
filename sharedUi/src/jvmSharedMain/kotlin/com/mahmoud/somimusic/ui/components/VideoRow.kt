package com.mahmoud.somimusic.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mahmoud.somimusic.data.model.ROW_ART_PX
import com.mahmoud.somimusic.data.model.Song
import com.mahmoud.somimusic.data.model.artworkAt
import com.mahmoud.somimusic.data.model.inReadingOrder

/**
 * One video from youtube.com, where the picture says more than a cover does and a
 * title is a sentence: the picture large, with its length in the corner, and two
 * lines for the title. [note] is what YouTube counts and dates it with.
 *
 * It swipes, holds and opens its menu as a [SongRow] does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(
    song: Song,
    note: String?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onSwipeToQueue: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    /** Off on the channel's own page, where every row would only name it again. */
    showChannel: Boolean = true,
    // The page's own colours, where it is tinted from a picture — see [SongRow].
    rowBackground: Color = MaterialTheme.colorScheme.background,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    activeTint: Color = MaterialTheme.colorScheme.primary,
) {
    SwipeToQueueBox(onSwipeToQueue = onSwipeToQueue, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBackground)
                .longPressMenuClickable(
                    onClick = onClick,
                    onLongClick = onLongPress,
                    liftPadding = PaddingValues(horizontal = PAGE_GUTTER),
                )
                .contextClick(onLongPress)
                .padding(horizontal = PAGE_GUTTER, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.trackArtSize(PICTURE_HEIGHT, isVideo = true)) {
                AsyncImage(
                    model = song.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .clip(PictureShape)
                        .thumbnailBorder(PictureShape)
                        .coverGround(),
                )
                song.durationText?.let { length ->
                    Text(
                        text = length,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
                if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) activeTint else titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                listOfNotNull(song.artist.takeIf { showChannel && it.isNotBlank() }, note).forEach { line ->
                    Text(
                        text = line.inReadingOrder(),
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            RowMoreButton(onClick = onLongPress, tint = subtitleColor)
        }
    }
}

/** What stands in for [VideoRow]s until YouTube has answered. */
fun LazyListScope.videoListSkeleton(count: Int = 7, keyPrefix: String = "skeleton:video") {
    items(count, key = { "$keyPrefix:$it" }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShimmerBox(Modifier.trackArtSize(PICTURE_HEIGHT, isVideo = true), PictureShape)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                ShimmerBox(Modifier.fillMaxWidth(0.92f).height(13.dp))
                ShimmerBox(Modifier.fillMaxWidth(0.66f).height(13.dp))
                ShimmerBox(Modifier.fillMaxWidth(0.42f).height(10.dp))
            }
        }
    }
}

private val PICTURE_HEIGHT = 76.dp
private val PictureShape = RoundedCornerShape(8.dp)
