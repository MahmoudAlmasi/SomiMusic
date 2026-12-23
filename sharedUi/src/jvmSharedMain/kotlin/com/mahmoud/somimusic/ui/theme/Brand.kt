package com.mahmoud.somimusic.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape

/** The lenses of Somi's glasses. It marks what is on, playing or next, and nothing else. */
val Amber = Color(0xFFFFA040)

/** What is written on [Amber]. */
val OnAmber = Color(0xFF1F1003)

/** The blue-black of her hair: the page at night. */
val Ink = Color(0xFF080A0E)

/**
 * One of the lenses, evened out left and right: the outline of every button that
 * starts the music, and what a mood is seen through on its card.
 *
 * Its weight sits above the middle of its box, so what is drawn on it does too;
 * see [LENS_CENTER].
 */
val LensShape: Shape = GenericShape { size, _ -> lens(size) }

/** The outline of [LensShape], filling a box of [size] at the origin. */
fun Path.lens(size: Size) {
    val x = size.width / 100f
    val y = size.height / 100f
    moveTo(50f * x, 8f * y)
    cubicTo(68f * x, 8f * y, 80f * x, 8.8f * y, 87f * x, 12.6f * y)
    cubicTo(94f * x, 16.6f * y, 96.6f * x, 23.6f * y, 95.4f * x, 33.4f * y)
    cubicTo(93.6f * x, 49f * y, 88.6f * x, 64.6f * y, 80f * x, 75.6f * y)
    cubicTo(72.4f * x, 85.4f * y, 62f * x, 91f * y, 50f * x, 91f * y)
    cubicTo(38f * x, 91f * y, 27.6f * x, 85.4f * y, 20f * x, 75.6f * y)
    cubicTo(11.4f * x, 64.6f * y, 6.4f * x, 49f * y, 4.6f * x, 33.4f * y)
    cubicTo(3.4f * x, 23.6f * y, 6f * x, 16.6f * y, 13f * x, 12.6f * y)
    cubicTo(20f * x, 8.8f * y, 32f * x, 8f * y, 50f * x, 8f * y)
    close()
}

/** How far above the middle of its box a lens has its own, as a part of its height. */
const val LENS_CENTER = 0.035f

/** Light through the lens while the music plays, and plain glass, [resting], while it doesn't. */
@Composable
fun lensColor(playing: Boolean, resting: Color = Color.White): State<Color> = animateColorAsState(
    targetValue = if (playing) Amber else resting,
    animationSpec = tween(360),
    label = "lens",
)
