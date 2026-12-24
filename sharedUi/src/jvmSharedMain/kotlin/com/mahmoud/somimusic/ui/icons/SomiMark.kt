package com.mahmoud.somimusic.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * SomiMusic's mark: Somi's glasses, with an equalizer in the lenses.
 *
 * It stands for the app wherever her portrait would be too small to make out,
 * for the DJ, and for a cover that is missing. The same drawing is in
 * ic_notification_logo.xml and in the launcher icons.
 */
val SomiMark: ImageVector by lazy {
    ImageVector.Builder(
        name = "SomiMark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(SOMI_MARK),
        pathFillType = PathFillType.EvenOdd,
        fill = SolidColor(Color.Black),
    ).build()
}

/** The glasses alone, on a grid of 24, with their lenses full. Even-odd. */
internal const val SOMI_FRAME =
    "M3.1,6.25H20.9C22.3,6.25,23,7.15,22.9,8.55L22.5,14.05C22.3,16.35,20.8,17.75,18.6,17.75L17.5,17.75" +
        "C15.3,17.75,13.75,16.35,13.45,14.05L13.25,12.4Q12,11.25,10.75,12.4L10.55,14.05" +
        "C10.25,16.35,8.7,17.75,6.5,17.75L5.4,17.75C3.2,17.75,1.7,16.35,1.5,14.05L1.1,8.55C1,7.15,1.7,6.25,3.1,6.25Z" +
        "M11.1,8.05H12.9L13.05,10.4Q12,9.55,10.95,10.4Z"

/** The bars in the lenses: where each one is across that grid, and how tall. */
internal val SOMI_BARS = listOf(
    3.96f to 3.3f,
    6.1f to 6.5f,
    8.26f to 4.5f,
    15.75f to 5.0f,
    17.9f to 6.8f,
    20.06f to 3.0f,
)

/** The whole mark, on the same grid. Even-odd. */
internal const val SOMI_MARK = SOMI_FRAME +
    "M3.28,10.92a0.68,0.68 0 0 1 1.35,0v1.95a0.68,0.68 0 0 1 -1.35,0Z" +
    "M5.42,9.32a0.68,0.68 0 0 1 1.35,0v5.15a0.68,0.68 0 0 1 -1.35,0Z" +
    "M7.58,10.32a0.68,0.68 0 0 1 1.35,0v3.15a0.68,0.68 0 0 1 -1.35,0Z" +
    "M15.07,10.07a0.68,0.68 0 0 1 1.35,0v3.65a0.68,0.68 0 0 1 -1.35,0Z" +
    "M17.22,9.17a0.68,0.68 0 0 1 1.35,0v5.45a0.68,0.68 0 0 1 -1.35,0Z" +
    "M19.38,11.07a0.68,0.68 0 0 1 1.35,0v1.65a0.68,0.68 0 0 1 -1.35,0Z"
