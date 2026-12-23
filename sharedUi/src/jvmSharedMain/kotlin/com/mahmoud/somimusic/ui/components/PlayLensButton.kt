package com.mahmoud.somimusic.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import com.mahmoud.somimusic.sharedui.resources.Res
import com.mahmoud.somimusic.sharedui.resources.play
import com.mahmoud.somimusic.ui.haptics.Haptic
import com.mahmoud.somimusic.ui.haptics.rememberHaptics
import com.mahmoud.somimusic.ui.icons.AppIcons
import com.mahmoud.somimusic.ui.theme.Amber
import com.mahmoud.somimusic.ui.theme.LENS_CENTER
import com.mahmoud.somimusic.ui.theme.LensShape
import com.mahmoud.somimusic.ui.theme.OnAmber
import org.jetbrains.compose.resources.stringResource

/** Plays the page or the card that it is on: the player's own lens, lit. */
@Composable
fun PlayLensButton(
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(Res.string.play),
) {
    val haptics = rememberHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "lensPress",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(LensShape)
            .background(Amber)
            .clickable(interactionSource = interactionSource, indication = null) {
                haptics.play(Haptic.Resume)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = AppIcons.Play,
            contentDescription = contentDescription,
            tint = OnAmber,
            modifier = Modifier.offset(y = size * -LENS_CENTER).size(size * 0.4f),
        )
    }
}
