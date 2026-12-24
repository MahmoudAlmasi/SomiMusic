package com.mahmoud.somimusic.ui.screens

import com.mahmoud.somimusic.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mahmoud.somimusic.data.model.HomeShelf
import com.mahmoud.somimusic.data.model.MoodGenre
import com.mahmoud.somimusic.data.model.MoodGenreSection
import com.mahmoud.somimusic.data.model.ShelfItem
import com.mahmoud.somimusic.data.model.UiState
import com.mahmoud.somimusic.ui.components.MessageState
import com.mahmoud.somimusic.ui.components.PAGE_GUTTER
import com.mahmoud.somimusic.ui.components.PullToRefresh
import com.mahmoud.somimusic.ui.components.ShimmerBox
import com.mahmoud.somimusic.ui.components.feedSkeleton
import com.mahmoud.somimusic.ui.components.TITLE_BESIDE_BACK
import com.mahmoud.somimusic.ui.components.TITLE_BESIDE_ACTIONS
import com.mahmoud.somimusic.ui.components.PageTitle
import com.mahmoud.somimusic.ui.theme.LensShape
import com.mahmoud.somimusic.ui.theme.Ink
import com.mahmoud.somimusic.ui.graphics.ColorUtils
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.luminance

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    state: UiState<List<MoodGenreSection>>,
    listState: LazyListState,
    onCategoryClick: (MoodGenre) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** The big "Explore" heading; the desktop's pages carry none. */
    showTitle: Boolean = true,
) {
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = moodColumns(maxWidth)
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (showTitle) {
                    item { PageTitle(stringResource(Res.string.explore), end = TITLE_BESIDE_ACTIONS) }
                }
                when (state) {
                    UiState.Loading -> item { ExploreSkeletonRows(columns) }
                    is UiState.Error -> item {
                        MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                    }
                    is UiState.Success -> {
                        // Moods and genres read as one grid; the server's
                        // grouping only decides the order.
                        val rows = state.data.flatMap(MoodGenreSection::items)
                            .distinctBy { it.browseId to it.params }
                            .chunked(columns)
                        items(rows, key = { row -> row.first().let { "${it.browseId}|${it.params}" } }) { row ->
                            MoodGenreRow(row = row, columns = columns, onCategoryClick = onCategoryClick)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodGenreRow(
    row: List<MoodGenre>,
    columns: Int,
    onCategoryClick: (MoodGenre) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MOOD_SPACING),
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = MOOD_SPACING),
    ) {
        row.forEach { item ->
            MoodGenreCard(
                item = item,
                onClick = { onCategoryClick(item) },
                modifier = Modifier.weight(1f),
            )
        }
        // Short rows keep their cards the size of a full row's.
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun MoodGenreCard(
    item: MoodGenre,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MoodGenreSleeve(
        item = item,
        modifier = modifier
            .aspectRatio(MOOD_CARD_ASPECT)
            .clip(MOOD_CARD_SHAPE)
            .clickable(onClick = onClick),
    )
}

/**
 * The category's cover as Somi sees it: through one of her lenses, on a card in
 * the category's colour. A mood has the colour that its cards have everywhere
 * else in the app.
 *
 * Only the artwork: the caller sizes, clips and makes it clickable, which is
 * how the TV app wraps the same sleeve in its own focus treatment.
 */
@Composable
fun MoodGenreSleeve(
    item: MoodGenre,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
) {
    val color = remember(item) { item.color().underWhite() }
    val outwards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Box(
        modifier.background(Brush.verticalGradient(listOf(lerp(color, Color.White, .04f), lerp(color, Ink, .55f)))),
    ) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                // The card's corner cuts into it, which leaves the title its room.
                .graphicsLayer {
                    translationX = outwards * size.width * .17f
                    translationY = size.height * .13f
                    shape = LensShape
                    clip = true
                }
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .22f), Color.White.copy(alpha = .06f)))),
        ) {
            item.thumbnailUrl?.let { artwork ->
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            // The lens is of the card's colour too.
                            val glass = Brush.verticalGradient(
                                listOf(color.copy(alpha = .10f), lerp(color, Ink, .55f).copy(alpha = .55f)),
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(glass)
                            }
                        },
                )
            }
        }
        WholeWords(
            text = item.title,
            style = titleStyle.copy(
                color = Color.White,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(Ink.copy(alpha = .45f), offset = Offset(0f, 1f), blurRadius = 8f),
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(.62f)
                .padding(start = 14.dp, top = 12.dp),
        )
    }
}

/**
 * [text] in up to three lines, set smaller where its longest word is wider than there
 * is room: "Konzentration" would be cut in two otherwise.
 */
@Composable
private fun WholeWords(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth - 1
        val fitting = remember(text, style, room, measurer) {
            val longest = text.split(' ').maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }
            if (longest <= room) style else style.copy(fontSize = style.fontSize * (room / longest.toFloat()).coerceAtLeast(.6f))
        }
        Text(text = text, style = fitting, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The card's colour. YouTube's own for a genre are pastel, and some are grey: they
 * are deepened until white can be read on them, and a grey gives way to a colour.
 */
private fun MoodGenre.color(): Color {
    mood?.let { return it.style().light }
    val hsl = FloatArray(3)
    stripeColor?.let { ColorUtils.colorToHSL(it.toInt(), hsl) }
    if (hsl[1] < .08f) {
        hsl[0] = (title.hashCode() and Int.MAX_VALUE) % GENRE_HUES * (360f / GENRE_HUES)
    }
    hsl[1] = hsl[1].coerceIn(.50f, .72f)
    hsl[2] = hsl[2].coerceIn(.36f, .46f)
    return Color(ColorUtils.HSLToColor(hsl))
}

private const val GENRE_HUES = 9

/** This colour, as light as it can be with white written on it. */
private fun Color.underWhite(): Color {
    var shade = 0f
    while (lerp(this, Ink, shade).luminance() > .3f) shade += .04f
    return lerp(this, Ink, shade)
}

/** Gap between mood cards, in both directions. */
private val MOOD_SPACING = 12.dp

private val MOOD_CARD_SHAPE = RoundedCornerShape(18.dp)

/** Width over height; a two-column phone row lands at about 100dp tall. */
const val MOOD_CARD_ASPECT = 1.72f

/**
 * The narrowest a mood card is let get before the row drops a column.
 *
 * Pitched so every phone still gets its two (the widest, 448dp, has room for
 * 1.8 of these), while a tablet or a window lays out as many as fit rather
 * than two cards each half a screen wide.
 */
private val MOOD_MIN_CARD_WIDTH = 220.dp

private const val MOOD_MAX_COLUMNS = 6

private fun moodColumns(available: Dp): Int {
    val row = available - PAGE_GUTTER * 2
    return ((row + MOOD_SPACING) / (MOOD_MIN_CARD_WIDTH + MOOD_SPACING)).toInt().coerceIn(2, MOOD_MAX_COLUMNS)
}

@Composable
private fun ExploreSkeletonRows(columns: Int) {
    Column(Modifier.padding(horizontal = PAGE_GUTTER)) {
        repeat(6) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MOOD_SPACING),
                modifier = Modifier.padding(bottom = MOOD_SPACING),
            ) {
                repeat(columns) {
                    ShimmerBox(Modifier.weight(1f).aspectRatio(MOOD_CARD_ASPECT), MOOD_CARD_SHAPE)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodGenrePlaylistsScreen(
    title: String,
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    onItemClick: (ShelfItem) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        item { PageTitle(title, start = TITLE_BESIDE_BACK, end = TITLE_BESIDE_ACTIONS) }
        when (state) {
            UiState.Loading -> feedSkeleton()
            is UiState.Error -> item {
                MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
            }
            is UiState.Success -> items(state.data, key = { it.title }) { shelf ->
                Shelf(shelf = shelf, onItemClick = onItemClick)
            }
        }
    }
}
