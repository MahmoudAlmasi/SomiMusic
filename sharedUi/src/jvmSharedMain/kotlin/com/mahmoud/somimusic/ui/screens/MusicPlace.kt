package com.mahmoud.somimusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.mahmoud.somimusic.ui.icons.AppIcons
import com.mahmoud.somimusic.ui.theme.LensShape

/** Somewhere music is kept that has no cover of its own. */
class MusicPlace internal constructor(internal val color: Color, internal val icon: ImageVector)

/** The place that [browseId] opens, or null for anything else. */
fun musicPlace(browseId: String?): MusicPlace? = when (browseId) {
    "local:downloads" -> MusicPlace(Color(0xFF2F6FB0), AppIcons.Download)
    "local:all" -> MusicPlace(Color(0xFF1C8A78), AppIcons.LibraryMusic)
    "local:cache" -> MusicPlace(Color(0xFF7A4FB5), AppIcons.Cached)
    "local:webdav" -> MusicPlace(Color(0xFFC4591B), AppIcons.Folder)
    "local:smb" -> MusicPlace(Color(0xFF55667E), AppIcons.Storage)
    else -> null
}

/** [place] on its card and at the head of its page: its glyph in the lens, on a colour of its own. */
@Composable
fun PlacePicture(place: MusicPlace, modifier: Modifier = Modifier) {
    val sky = remember(place.color) { sky(place.color) }
    BoxWithConstraints(modifier.background(sky), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize(0.78f).clip(LensShape).background(Color.White.copy(alpha = 0.16f)))
        Icon(
            imageVector = place.icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(maxWidth * 0.26f),
        )
    }
}
