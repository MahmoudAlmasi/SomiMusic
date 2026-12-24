package com.mahmoud.somimusic.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The floating top bar's own height, above whatever inset it is sitting under.
 *
 * The single source of truth for it: the bar lays itself out to this, and
 * everything that has to clear the bar — page content padding, either top
 * backdrop, fixed headers that sit directly beneath it — measures from here
 * rather than from a copy of the number.
 */
val TopBarContentHeight = 52.dp

/**
 * The breathing room between the bar's bottom edge and the first thing under
 * it, so content rests below the glass instead of against it.
 */
val TopBarContentGap = 12.dp

/**
 * The titles that stand on the top bar's line, each by how much of its height it
 * has gone up with its page: 0 at rest, 1 once it has left.
 *
 * What fades the page out behind the bar asks here first, or it would fade the
 * title too. Two pages in the middle of a transition each have one.
 */
class TopBarTitles(private val top: () -> Float) {
    private val gone = mutableStateMapOf<Any, Float>()

    /** How much of the fade to draw, or null where no title is in its way. */
    fun fade(): Float? = gone.values.minOrNull()

    internal fun report(title: Any, y: Float, height: Float) {
        val now = ((top() - y) / height).coerceIn(0f, 1f)
        if (gone[title] != now) gone[title] = now
    }

    internal fun remove(title: Any) {
        gone.remove(title)
    }
}

/** Null where there is no bar for a title to share a line with. */
val LocalTopBarTitles = staticCompositionLocalOf<TopBarTitles?> { null }

/** Where a page's name begins: at the page's edge, or beside the back button. */
val TITLE_BESIDE_BACK = 70.dp

/** What the account's and the studio's buttons take of a tab's line, and with one more beside them. */
val TITLE_BESIDE_ACTIONS = 128.dp
val TITLE_BESIDE_MORE_ACTIONS = 180.dp

/**
 * A page's name, on the line of the floating buttons rather than under it, so the
 * page begins right below them. It goes up with the page and leaves the line to
 * the buttons.
 *
 * It belongs first in a page that is padded clear of the top bar, and reaches up
 * into that padding. A long name is set smaller, and then on two lines, before
 * any of it is cut off.
 */
@Composable
fun PageTitle(
    text: String,
    modifier: Modifier = Modifier,
    start: Dp = PAGE_GUTTER,
    end: Dp = PAGE_GUTTER,
    color: Color = MaterialTheme.colorScheme.onBackground,
) {
    val titles = LocalTopBarTitles.current
    val key = remember { Any() }
    DisposableEffect(titles) { onDispose { titles?.remove(key) } }
    val height = with(LocalDensity.current) { TopBarContentHeight.toPx() }
    BasicText(
        text = text,
        style = MaterialTheme.typography.displaySmall.copy(color = color),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = 17.sp,
            maxFontSize = MaterialTheme.typography.displaySmall.fontSize,
            stepSize = 1.sp,
        ),
        modifier = modifier
            .semantics { heading() }
            .layout { measurable, constraints ->
                val lift = (TopBarContentHeight + TopBarContentGap).roundToPx()
                val placeable = measurable.measure(constraints.copy(minHeight = 0))
                // Never nothing at all: a list drops an item with no height as soon
                // as the page moves, and the title with it.
                layout(placeable.width, TITLE_FOOT.roundToPx()) { placeable.placeRelative(0, -lift) }
            }
            .onGloballyPositioned { titles?.report(key, it.positionInRoot().y, height) }
            .height(TopBarContentHeight)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(start = start, end = end),
    )
}

/** What the title takes of the page below the bar. */
private val TITLE_FOOT = 4.dp
