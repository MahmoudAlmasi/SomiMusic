package com.mahmoud.somimusic.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.mahmoud.somimusic.data.settings.AppFont

/*
 * Amber on the blue-black of her hair. The covers bring every other colour, so
 * the rest of the scheme keeps to one cool grey in five depths.
 */
private val DarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = OnAmber,
    primaryContainer = Color(0xFF3A2410),
    onPrimaryContainer = Color(0xFFFFD3A6),
    inversePrimary = Color(0xFFAD4B00),
    secondary = Color(0xFFA9C1DE),
    onSecondary = Color(0xFF0E1A28),
    secondaryContainer = Color(0xFF1F2D3E),
    onSecondaryContainer = Color(0xFFD5E4F5),
    tertiary = Color(0xFFF0A3A8),
    onTertiary = Color(0xFF3A0F14),
    tertiaryContainer = Color(0xFF4A2226),
    onTertiaryContainer = Color(0xFFFFDADB),
    background = Ink,
    onBackground = Color(0xFFF4F6F8),
    surface = Color(0xFF10141A),
    onSurface = Color(0xFFF4F6F8),
    surfaceVariant = Color(0xFF1A2028),
    onSurfaceVariant = Color(0xFF96A1B0),
    surfaceContainerLowest = Color(0xFF080A0E),
    surfaceContainerLow = Color(0xFF10141A),
    surfaceContainer = Color(0xFF151A21),
    surfaceContainerHigh = Color(0xFF1A2028),
    surfaceContainerHighest = Color(0xFF222A34),
    surfaceBright = Color(0xFF2C3541),
    surfaceDim = Color(0xFF080A0E),
    inverseSurface = Color(0xFFF4F6F8),
    inverseOnSurface = Color(0xFF10151C),
    outline = Color(0xFF2C3541),
    outlineVariant = Color(0xFF222A34),
    error = Color(0xFFFF7A70),
    onError = Color(0xFF3B0704),
    errorContainer = Color(0xFF4E1713),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** The same by day. Amber can't be read on white, so here it is the amber of the frame's shadow. */
private val LightColors = lightColorScheme(
    primary = Color(0xFFAD4B00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3C7),
    onPrimaryContainer = Color(0xFF3A1800),
    inversePrimary = Amber,
    secondary = Color(0xFF33597F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E6F4),
    onSecondaryContainer = Color(0xFF0B2136),
    tertiary = Color(0xFF97404A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDADC),
    onTertiaryContainer = Color(0xFF3E0610),
    background = Color.White,
    onBackground = Color(0xFF10151C),
    surface = Color(0xFFF5F7FA),
    onSurface = Color(0xFF10151C),
    surfaceVariant = Color(0xFFECEFF4),
    onSurfaceVariant = Color(0xFF5A6573),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F7FA),
    surfaceContainer = Color(0xFFF0F3F7),
    surfaceContainerHigh = Color(0xFFECEFF4),
    surfaceContainerHighest = Color(0xFFE3E8EE),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDDE3EA),
    inverseSurface = Color(0xFF1A2028),
    inverseOnSurface = Color(0xFFF4F6F8),
    outline = Color(0xFFD9DFE7),
    outlineVariant = Color(0xFFE6EAF0),
    error = Color(0xFFC22F25),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

/** The type scale. [title] is what screens, shelves and songs are announced in, [text] everything else. */
private fun typography(title: FontFamily, text: FontFamily): Typography {
    fun style(family: FontFamily, size: Float, weight: FontWeight, tracking: Float = 0f) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        letterSpacing = tracking.sp,
        lineHeight = 1.22.em,
        // Also for a single line, which would otherwise take the height that the font asks for.
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    return Typography(
        displayLarge = style(title, 34f, FontWeight.W800, -0.3f),
        displayMedium = style(title, 32f, FontWeight.W800, -0.3f),
        displaySmall = style(title, 28f, FontWeight.W800, -0.2f),
        headlineLarge = style(title, 30f, FontWeight.W800, -0.2f),
        headlineMedium = style(title, 22f, FontWeight.W700, -0.1f),
        headlineSmall = style(title, 24f, FontWeight.W700, -0.1f),
        titleLarge = style(title, 20f, FontWeight.W700),
        titleMedium = style(text, 16f, FontWeight.W600),
        titleSmall = style(text, 14f, FontWeight.W600),
        bodyLarge = style(text, 16f, FontWeight.W400),
        bodyMedium = style(text, 14f, FontWeight.W400),
        bodySmall = style(text, 12f, FontWeight.W400),
        labelLarge = style(text, 14f, FontWeight.W600),
        labelMedium = style(text, 12f, FontWeight.W600),
        labelSmall = style(text, 11f, FontWeight.W600),
    )
}

@Composable
fun SomiMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    content: @Composable () -> Unit,
) {
    val typography = remember(font) {
        when (font) {
            AppFont.DEFAULT -> typography(SomiType.Title, SomiType.Text)
            AppFont.SYSTEM -> typography(FontFamily.Default, FontFamily.Default)
        }
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = typography,
        content = content,
    )
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 *
 * Behind a navigation bar with buttons Android lays a scrim, light or dark to go
 * with them. [seeThrough] is for a page that would rather have its own background
 * there, all the way down.
 */
@Composable
fun SystemBarIcons(dark: Boolean, seeThrough: Boolean = false) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = !seeThrough
    }
}

/**
 * [SystemBarIcons] for a sheet in the app's theme. A sheet is a window of its own,
 * and M3 has its bars follow the phone's theme: on a phone in light mode there was
 * a white bar under every dark sheet.
 */
@Composable
fun SheetBarIcons() = SystemBarIcons(dark = MaterialTheme.colorScheme.background.luminance() > 0.5f)

