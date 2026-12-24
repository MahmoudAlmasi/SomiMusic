package com.mahmoud.somimusic.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.dp
import com.mahmoud.somimusic.data.model.TopPickMood
import com.mahmoud.somimusic.ui.icons.SOMI_BARS
import com.mahmoud.somimusic.ui.icons.SOMI_FRAME
import com.mahmoud.somimusic.ui.theme.Ink
import com.mahmoud.somimusic.ui.theme.lens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The pictures of the cards that have none of their own. All of them are the
 * logo taken further: a colour that goes down to ink, one of Somi's lenses, and
 * in the lens the sound of what the card is about.
 */

/** [light] is the colour of the sky, [wave] what is drawn on it, and [periodMs] how long one round of the wave takes. */
internal class MoodStyle(val light: Color, val wave: Color, val periodMs: Int, val bars: Int = 13)

internal fun TopPickMood.style(): MoodStyle = when (this) {
    TopPickMood.ENERGY -> MoodStyle(Color(0xFF23A846), Color(0xFFE0F7B0), 3_000)
    TopPickMood.RELAX -> MoodStyle(Color(0xFF3796D8), Color(0xFFC4EAFF), 6_000)
    TopPickMood.FEELING_BLUE -> MoodStyle(Color(0xFF3450C4), Color(0xFF9FD0FF), 5_000)
    TopPickMood.FEEL_GOOD -> MoodStyle(Color(0xFFE0A010), Color(0xFFFFEDB4), 4_000)
    TopPickMood.FOCUS -> MoodStyle(Color(0xFFD9761A), Color(0xFFFFDDB4), 5_000)
    TopPickMood.HEARTBREAK -> MoodStyle(Color(0xFFD23A2E), Color(0xFFFFB9A8), 4_000)
    TopPickMood.LOVE -> MoodStyle(Color(0xFFDB4B8C), Color(0xFFFFC6E0), 2_400)
    TopPickMood.AFTER_HOURS -> MoodStyle(Color(0xFF5A38B0), Color(0xFFCFBEFF), 6_000)
    TopPickMood.ALONE_TIME -> MoodStyle(Color(0xFF2C6E8C), Color(0xFFB2E4F5), 6_000)
    TopPickMood.CHILL -> MoodStyle(Color(0xFF168C86), Color(0xFFAFF0E8), 6_000)
    TopPickMood.COMMUTING -> MoodStyle(Color(0xFF1C8560), Color(0xFFB0EED4), 2_400)
    TopPickMood.EATING_COOKING -> MoodStyle(Color(0xFFCB5F20), Color(0xFFFFD6B0), 4_000)
    TopPickMood.EVENING -> MoodStyle(Color(0xFF3B4DB0), Color(0xFFC0CCFF), 8_000)
    TopPickMood.FITNESS -> MoodStyle(Color(0xFF86A81C), Color(0xFFF0FFB4), 2_000)
    TopPickMood.GAMING -> MoodStyle(Color(0xFF2B9636), Color(0xFFBEFFB8), 4_000)
    TopPickMood.HOME -> MoodStyle(Color(0xFF16896C), Color(0xFFB0F2DE), 6_000)
    TopPickMood.MORNING -> MoodStyle(Color(0xFFE28A24), Color(0xFFFFE6B4), 7_000)
    TopPickMood.MOTIVATION -> MoodStyle(Color(0xFFC42A54), Color(0xFFFFBCCC), 2_400)
    TopPickMood.OUTDOORS -> MoodStyle(Color(0xFF528C28), Color(0xFFD8F5B2), 7_000)
    TopPickMood.PARTY -> MoodStyle(Color(0xFFB8307A), Color(0xFFFFC8E4), 3_000)
    TopPickMood.SLEEP -> MoodStyle(Color(0xFF3A3C9A), Color(0xFFCACEFF), 8_000)
    TopPickMood.SOCIAL -> MoodStyle(Color(0xFFD0557A), Color(0xFFFFD4E0), 4_000)
    TopPickMood.SPORTS -> MoodStyle(Color(0xFF2470C4), Color(0xFFC0DCFF), 2_400)
    TopPickMood.SUMMERTIME -> MoodStyle(Color(0xFFEC8A12), Color(0xFFFFE9B4), 6_000)
    TopPickMood.HOLIDAY -> MoodStyle(Color(0xFFB83434), Color(0xFFFFCCCC), 7_000)
    // The week: five quiet days and two loud ones.
    TopPickMood.WEEKEND -> MoodStyle(Color(0xFF7E48C4), Color(0xFFE4D0FF), 3_000, bars = 7)
    TopPickMood.WELLBEING -> MoodStyle(Color(0xFF3AA588), Color(0xFFCCF7E8), 7_000)
    TopPickMood.WORK -> MoodStyle(Color(0xFF4666C0), Color(0xFFCAD6FF), 5_000)
}

/**
 * What the mood sounds like: how tall the wave stands at [x], 0 to 1 across the
 * lens, when it is [t], 0 to 1, through its loop. Every [t] is multiplied by a
 * whole number, so that the end of the loop meets its beginning.
 */
private fun TopPickMood.wave(x: Float, t: Float): Float = when (this) {
    TopPickMood.ENERGY -> 0.25f + 0.75f * bounce(x * 4.5f + t * 2f) * (0.55f + 0.45f * swell(x * 2f + 0.2f - t))
    TopPickMood.RELAX -> 0.14f + 0.62f * swell(x * 1.1f - t).pow(2)
    TopPickMood.FEELING_BLUE -> 0.1f + 0.72f * (1f - x) * (0.75f + 0.25f * swell(x * 3f + t))
    TopPickMood.FEEL_GOOD -> 0.16f + 0.7f * bounce(x * 3f + t)
    TopPickMood.FOCUS -> 0.34f + 0.5f * hill(x, 0.08f + 0.84f * swell(t - 0.25f), 0.07f)
    TopPickMood.HEARTBREAK -> 0.06f + 0.8f * (hill(x, 0.2f, 0.16f) + hill(x, 0.8f, 0.16f)) * (0.85f + 0.15f * swell(t + x))
    TopPickMood.LOVE ->
        0.12f + 0.8f * (hill(x, 0.36f, 0.13f) + 0.8f * hill(x, 0.66f, 0.13f)) * (0.72f + 0.28f * swell(t * 2f).pow(3))
    TopPickMood.AFTER_HOURS -> 0.1f + 0.42f * swell(x * 1.6f + t) * swell(x * 0.7f - t) + 0.12f * hill(x, 0.68f, 0.2f)
    TopPickMood.ALONE_TIME -> 0.08f + 0.78f * hill(x, 0.5f, 0.13f + 0.03f * swell(t))
    TopPickMood.CHILL -> 0.2f + 0.3f * swell(x * 2f - t)
    TopPickMood.COMMUTING -> if ((x * 4f + t) % 1f < 0.5f) 0.62f else 0.16f
    TopPickMood.EATING_COOKING ->
        0.12f + 0.6f * (hill(x, 0.2f, 0.09f) + hill(x, 0.5f, 0.09f) + hill(x, 0.8f, 0.09f)) * (0.6f + 0.4f * swell(t + x * 1.3f))
    TopPickMood.EVENING -> 0.1f + 0.66f * dome(x) * (1f - 0.35f * x) * (0.9f + 0.1f * swell(t))
    TopPickMood.FITNESS -> ((x + 1f - t) % 1f).let { at -> 0.12f + 0.85f * hill(at, 0.5f, 0.06f) + 0.35f * hill(at, 0.36f, 0.04f) }
    TopPickMood.GAMING -> ceil(4f * (0.12f + 0.8f * swell(x * 2.3f + t * 2f) * swell(x * 5f - t))) / 4f * 0.86f
    TopPickMood.HOME -> 0.18f + 0.64f * roof(x) * (0.94f + 0.06f * swell(t))
    TopPickMood.MORNING -> 0.1f + 0.74f * sqrt(max(0f, 1f - (1f - x).pow(2) * 1.1f)) * (0.88f + 0.12f * swell(t + x))
    TopPickMood.MOTIVATION -> 0.1f + 0.82f * x.pow(1.4f) * (0.85f + 0.15f * swell(t * 2f - x))
    TopPickMood.OUTDOORS -> 0.12f + 0.56f * hill(x, 0.26f, 0.2f) + 0.76f * hill(x, 0.74f, 0.15f) * (0.94f + 0.06f * swell(t))
    TopPickMood.PARTY -> 0.18f + 0.78f * swell(x * 5.3f + t * 3f) * swell(x * 2.1f - t * 2f + 0.3f)
    TopPickMood.SLEEP -> 0.07f + 0.16f * swell(x * 0.8f - t)
    TopPickMood.SOCIAL -> 0.2f + 0.66f * (hill(x, 0.27f, 0.17f) * swell(t) + hill(x, 0.73f, 0.17f) * swell(t + 0.5f))
    TopPickMood.SPORTS -> 0.14f + 0.76f * ((x * 2.5f + t) % 1f)
    TopPickMood.SUMMERTIME -> 0.44f + 0.42f * bounce(x * 6f + t) * (0.6f + 0.4f * swell(x))
    TopPickMood.HOLIDAY -> (roof(x) * 3.99f).let { tier -> 0.1f + 0.8f * (floor(tier) / 4f * 0.7f + tier % 1f * 0.3f) } *
        (0.95f + 0.05f * swell(t))
    TopPickMood.WEEKEND -> if (x < 0.7f) 0.2f + 0.05f * swell(t + x) else 0.72f + 0.16f * swell(t * 2f + x * 2f)
    TopPickMood.WELLBEING -> (0.16f + 0.5f * dome(x)) * (0.62f + 0.38f * swell(t))
    // Written up to where the cursor is.
    TopPickMood.WORK -> if (x < 0.1f + 0.8f * t) 0.3f + 0.2f * ((x * 12f).roundToInt() % 2) else 0.1f
}

private fun swell(v: Float): Float = 0.5f + 0.5f * sin(2f * PI.toFloat() * v)
private fun bounce(v: Float): Float = abs(sin(PI.toFloat() * v))
private fun hill(x: Float, center: Float, width: Float): Float = exp(-((x - center) / width).pow(2))
private fun dome(x: Float): Float = sqrt(max(0f, 1f - (2f * x - 1f).pow(2)))
private fun roof(x: Float): Float = 1f - abs(2f * x - 1f)

/** The moment of its loop in which a mood that holds still is drawn: one that says what it is. */
private fun TopPickMood.stillPhase(): Float = when (this) {
    TopPickMood.FITNESS -> 0.5f
    TopPickMood.WORK -> 0.7f
    TopPickMood.FOCUS -> 0.3f
    TopPickMood.SOCIAL -> 0.1f
    else -> 0.18f
}

/** A sky in [light] that has gone down to ink where the caption stands. */
internal fun sky(light: Color): Brush = Brush.verticalGradient(
    0f to lerp(light, Color.White, 0.05f),
    0.5f to lerp(light, Ink, 0.34f),
    1f to lerp(light, Ink, 0.84f),
)

private class LensArt(val path: Path, val glass: Brush, val sky: Brush, val left: Float, val top: Float, val side: Float)

/** The mood's wave, seen through the lens. */
@Composable
internal fun MoodArt(
    mood: TopPickMood,
    style: MoodStyle,
    modifier: Modifier,
    square: Boolean = false,
    /** Drawn at rest — see [stillPhase] — and never asks for a frame. */
    still: Boolean = false,
) {
    // Read only in the draw below, so a frame of the loop redraws this canvas
    // and recomposes nothing.
    val loop = if (still) null else loopPhase(style.periodMs)
    val art = remember(style.light, square) {
        SizeCache { size ->
            // Most of the card's width, but never down into the caption.
            val side = if (square) size.width * 0.84f else minOf(size.width * 0.86f, size.height * 0.66f)
            val top = if (square) (size.height - side * 0.98f) / 2f else size.height * 0.045f
            LensArt(
                path = Path().apply { lens(Size(side, side)) },
                glass = Brush.verticalGradient(
                    listOf(style.wave.copy(alpha = 0.30f), style.wave.copy(alpha = 0.05f)),
                    startY = 0f,
                    endY = side * 0.92f,
                ),
                sky = sky(style.light),
                left = (size.width - side) / 2f,
                top = top,
                side = side,
            )
        }
    }
    Canvas(if (still) modifier else modifier.then(RetainedArt)) {
        val drawn = art.get(size)
        val phase = loop?.value ?: mood.stillPhase()
        drawRect(drawn.sky)
        translate(drawn.left, drawn.top) {
            drawPath(drawn.path, drawn.glass)
            wave(style.bars, drawn.side, style.wave) { mood.wave(it, phase) }
        }
    }
}

/** [bars] bars across a lens of [side], each as tall as [height] says for its place, 0 to 1 from left to right. */
private fun DrawScope.wave(bars: Int, side: Float, color: Color, height: (Float) -> Float) {
    val width = side * if (bars < 10) 0.056f else 0.033f
    val across = side * 0.62f
    val middle = side * 0.465f
    for (index in 0 until bars) {
        val share = index / (bars - 1f)
        val x = (side - across) / 2f + share * across
        val reach = max(0f, (height(share).coerceIn(0f, 1f) * side * 0.58f - width) / 2f)
        drawLine(color, Offset(x, middle - reach), Offset(x, middle + reach), width, StrokeCap.Round)
    }
}

/** The listener's own station: the logo itself, with the music running in both lenses. */
@Composable
internal fun PersonalStationArt(modifier: Modifier) {
    val phase by loopPhase(STATION_PERIOD_MS)
    val frame = remember { addPathNodes(SOMI_FRAME).toPath().apply { fillType = PathFillType.EvenOdd } }
    val sky = remember { sky(Color(0xFFFF9A3C)) }
    Canvas(modifier.then(RetainedArt)) {
        drawRect(sky)
        // The mark is drawn on a grid of 24.
        val unit = size.width * 0.9f / 24f
        translate(size.width * 0.05f, size.height * 0.36f - 12f * unit) {
            scale(unit, unit, pivot = Offset.Zero) {
                drawPath(frame, STATION_GLASS)
                SOMI_BARS.forEachIndexed { index, (x, tall) ->
                    val reach = tall / 2f * (0.45f + 0.75f * swell(phase * (2 + index % 2) + index * 0.23f))
                    drawLine(STATION_LIGHT, Offset(x, 11.9f - reach), Offset(x, 11.9f + reach), 1.3f, StrokeCap.Round)
                }
            }
        }
    }
}

private val STATION_GLASS = Color(0xFF1F1003)
private val STATION_LIGHT = Color(0xFFFFC98F)

/** The station of what the listener has yet to hear: light going out from a lens into the dark. */
@Composable
internal fun DiscoveryStationArt(modifier: Modifier) {
    val phase by loopPhase(STATION_PERIOD_MS)
    val sky = remember { sky(Color(0xFF3B78B5)) }
    val lens = remember { Path().apply { lens(Size(1f, 1f)) } }
    Canvas(modifier.then(RetainedArt)) {
        drawRect(sky)
        val center = Offset(size.width / 2f, size.height * 0.36f)
        fun around(side: Float, draw: DrawScope.() -> Unit) {
            // The lens' own middle is a little above that of its box.
            translate(center.x - side / 2f, center.y - side * 0.465f) { scale(side, side, pivot = Offset.Zero) { draw() } }
        }
        val line = 2.dp.toPx()
        repeat(DISCOVERY_RINGS) { ring ->
            val out = (ring + phase * 3f) / DISCOVERY_RINGS % 1f
            val side = size.width * (0.24f + 0.86f * out)
            val alpha = 0.75f * (1f - out) * (out * 8f).coerceAtMost(1f)
            around(side) { drawPath(lens, DISCOVERY_LIGHT.copy(alpha = alpha), style = Stroke(line / side)) }
        }
        around(size.width * 0.24f) { drawPath(lens, DISCOVERY_LIGHT) }
    }
}

private const val DISCOVERY_RINGS = 5
private val DISCOVERY_LIGHT = Color(0xFFD4E8FB)
