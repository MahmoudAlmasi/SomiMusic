package com.mahmoud.somimusic.data.model

/**
 * The same line, with each of the parts between its dots kept in its own reading order.
 *
 * A number is drawn the way the letters before it run, and leaves its unit behind when
 * that isn't the way the line runs: "گروه شب‌تاب · 2,200 min" would show the amount to
 * the left of the name and "min" to the right of it. Closed off from each other, the
 * parts stand in the order they are listed in, from the side the app is read from.
 *
 * A line whose parts all run the same way comes back as it was.
 */
fun String.inReadingOrder(): String {
    val parts = split(Dots)
    val fromRight = parts.count { part -> part.any { it.isReadFromRight() } }
    if (fromRight == 0 || fromRight == parts.size) return this
    return replace(Dots) { "$CLOSE${it.value}$OPEN" }.let { "$OPEN$it$CLOSE" }
}

/** Hebrew, Arabic and the scripts between them. Their digits are left out: those run from the left. */
private fun Char.isReadFromRight(): Boolean =
    (this in '\u0590'..'\u08FF' && !isDigit()) || this in '\uFB1D'..'\uFDFF' || this in '\uFE70'..'\uFEFC'

private val Dots = Regex(" [·•] ")

/** Unicode's marks around a text that is to be laid out by itself. Nothing is drawn for them. */
private const val OPEN = '\u2068'
private const val CLOSE = '\u2069'
