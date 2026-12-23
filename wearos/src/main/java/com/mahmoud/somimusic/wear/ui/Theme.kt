package com.mahmoud.somimusic.wear.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography
import com.mahmoud.somimusic.wear.R

/**
 * Mona Sans, as on the phone: one variable font for every weight. What it has no
 * letters for, a title in Persian or Japanese, comes from the system's typefaces.
 */
private val MonaSans = FontFamily(listOf(400, 500, 600, 700).map(::MonaSansFont))

@OptIn(ExperimentalTextApi::class)
private class MonaSansFont(weight: Int) : AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
    override val weight = FontWeight(weight)
    override val style = FontStyle.Normal
}

private object Loader : AndroidFont.TypefaceLoader {
    override fun loadBlocking(context: Context, font: AndroidFont): Typeface {
        val weight = font.weight.weight
        val variable = Font.Builder(context.resources, R.font.mona_sans)
            .setWeight(weight)
            .setFontVariationSettings("'wght' $weight")
            .build()
        return Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(variable).build())
            .setSystemFallback("sans-serif")
            .build()
    }

    override suspend fun awaitLoad(context: Context, font: AndroidFont) = loadBlocking(context, font)
}

/** The phone's: what is on, playing or liked. */
val Amber = Color(0xFFFFA040)

/** Text under text. */
val Secondary = Color(0xFF96A1B0)

/** What a row or a button stands on. */
val Cell = Color(0xFF1A2028)
val CellPressed = Color(0xFF2A323D)

object WearType {
    val title = TextStyle(fontFamily = MonaSans, fontWeight = FontWeight.W600, fontSize = 15.sp)
    val subtitle = TextStyle(fontFamily = MonaSans, fontWeight = FontWeight.W400, fontSize = 13.sp)
    val header = TextStyle(fontFamily = MonaSans, fontWeight = FontWeight.W700, fontSize = 17.sp)
    val row = TextStyle(fontFamily = MonaSans, fontWeight = FontWeight.W500, fontSize = 14.sp)
    val rowSub = TextStyle(fontFamily = MonaSans, fontWeight = FontWeight.W400, fontSize = 12.sp)
    val button = TextStyle(fontFamily = MonaSans, fontWeight = FontWeight.W600, fontSize = 14.sp)
    val caption = TextStyle(fontFamily = MonaSans, fontWeight = FontWeight.W500, fontSize = 11.sp)
}

@Composable
fun SomiMusicWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme(
            primary = Amber,
            onPrimary = Color(0xFF1F1003),
            background = Color.Black,
            onBackground = Color(0xFFF4F6F8),
            onSurface = Color(0xFFF4F6F8),
            onSurfaceVariant = Secondary,
            surfaceContainer = Cell,
        ),
        typography = Typography(defaultFontFamily = MonaSans),
        content = content,
    )
}
