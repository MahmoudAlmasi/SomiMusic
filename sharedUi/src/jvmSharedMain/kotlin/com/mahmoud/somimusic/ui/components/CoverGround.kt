package com.mahmoud.somimusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import com.mahmoud.somimusic.ui.icons.SOMI_MARK
import androidx.compose.ui.graphics.Color

/**
 * What a cover lies on. Where there is none, SomiMusic's mark shows, barely
 * lighter than the ground.
 */
@Composable
fun Modifier.coverGround(
    ground: Color = MaterialTheme.colorScheme.surfaceVariant,
    mark: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
): Modifier =
    background(ground).drawBehind {
        // The mark is drawn on a grid of 24.
        val unit = size.minDimension * 0.52f / 24f
        translate((size.width - 24f * unit) / 2f, (size.height - 24f * unit) / 2f) {
            scale(unit, unit, pivot = Offset.Zero) { drawPath(MARK, mark) }
        }
    }

private val MARK: Path by lazy { addPathNodes(SOMI_MARK).toPath().apply { fillType = PathFillType.EvenOdd } }
