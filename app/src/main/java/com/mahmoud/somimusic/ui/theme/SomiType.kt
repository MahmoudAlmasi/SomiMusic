package com.mahmoud.somimusic.ui.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily as AndroidFontFamily
import android.graphics.fonts.FontStyle as AndroidFontStyle
import android.os.Build
import androidx.annotation.FontRes
import androidx.annotation.RequiresApi
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.mahmoud.somimusic.R
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * What SomiMusic is set in: Mona Sans, and Vazirmatn wherever a text is in
 * Arabic script, inside a line as well.
 *
 * Both are variable fonts, so one file holds every weight, and in Mona Sans
 * every width too. Titles are set wider than what stands under them, the way
 * the lettering on an amplifier is.
 */
object SomiType {
    private const val NORMAL = 100
    private const val WIDE = 116

    val Text: FontFamily = family(NORMAL)
    val Title: FontFamily = family(WIDE)

    private val typefaces = ConcurrentHashMap<Pair<Int, Int>, Typeface>()

    /** For what is drawn on a canvas rather than by Compose. */
    fun typeface(context: Context, weight: Int, wide: Boolean = false): Typeface =
        typeface(context, weight, if (wide) WIDE else NORMAL)

    private fun typeface(context: Context, weight: Int, width: Int): Typeface =
        typefaces.getOrPut(weight to width) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                both(context, weight, width)
            } else {
                one(context, weight, width)
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun both(context: Context, weight: Int, width: Int): Typeface {
        fun family(font: ByteBuffer, axes: String) = AndroidFontFamily.Builder(
            Font.Builder(font).setWeight(weight).setFontVariationSettings(axes).build(),
        ).build()
        return Typeface.CustomFallbackBuilder(family(latin(context), "'wght' $weight, 'wdth' $width"))
            .addCustomFallback(family(arabic(context), "'wght' $weight"))
            .setStyle(AndroidFontStyle(weight, AndroidFontStyle.FONT_SLANT_UPRIGHT))
            .setSystemFallback("sans-serif")
            .build()
    }

    /** Before Android 10 a typeface can't be put together from two fonts, so the language decides which one it is. */
    private fun one(context: Context, weight: Int, width: Int): Typeface {
        val persian = context.resources.configuration.locales[0]?.language == "fa"
        val font = ResourcesCompat.getFont(context, if (persian) R.font.vazirmatn else R.font.mona_sans)
        return Paint().run {
            typeface = font
            fontVariationSettings = "'wght' $weight, 'wdth' $width"
            typeface
        }
    }

    private var latin: ByteBuffer? = null
    private var arabic: ByteBuffer? = null

    private fun latin(context: Context) = latin ?: read(context, R.font.mona_sans).also { latin = it }
    private fun arabic(context: Context) = arabic ?: read(context, R.font.vazirmatn).also { arabic = it }

    /** Read once and shared by every weight and width that is made of it. */
    private fun read(context: Context, @FontRes font: Int): ByteBuffer {
        @Suppress("ResourceType")
        val bytes = context.resources.openRawResource(font).use { it.readBytes() }
        return ByteBuffer.allocateDirect(bytes.size).apply { put(bytes).rewind() }
    }

    private fun family(width: Int) = FontFamily(listOf(400, 500, 600, 700, 800, 900).map { SomiFont(it, width) })

    @OptIn(ExperimentalTextApi::class)
    private class SomiFont(weight: Int, val width: Int) :
        AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
        override val weight = FontWeight(weight)
        override val style = FontStyle.Normal
    }

    private object Loader : AndroidFont.TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface {
            font as SomiFont
            return typeface(context, font.weight.weight, font.width)
        }

        override suspend fun awaitLoad(context: Context, font: AndroidFont) = loadBlocking(context, font)
    }
}
