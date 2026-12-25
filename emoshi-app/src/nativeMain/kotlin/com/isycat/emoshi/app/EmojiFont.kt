package com.isycat.emoshi.app

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.Typeface

/**
 * The system's colour emoji font. Asked for by name: left to find a font for an emoji, Skia may take a symbol font that
 * draws it in one colour.
 */
internal fun systemEmojiTypeface(): Typeface? {
    for (name in listOf("Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji")) {
        val typeface = FontMgr.default.matchFamilyStyle(name, FontStyle.NORMAL) ?: continue
        if (typeface.familyName == name) return typeface
    }
    return null
}

/** Whether the font has one picture for the whole of [emoji], rather than none or one for each of its parts. */
internal fun Typeface.draws(emoji: String): Boolean {
    // Asked for each character by itself first: a line of text takes what its font lacks from another.
    var at = 0
    while (at < emoji.length) {
        val pair = emoji[at].isHighSurrogate()
        val point = if (pair) 0x10000 + ((emoji[at].code - 0xD800) shl 10) + (emoji[at + 1].code - 0xDC00) else emoji[at].code
        if (point != JOINER && point != PICTURE_SELECTOR && getUTF32Glyph(point) == 0.toShort()) return false
        at += if (pair) 2 else 1
    }
    return TextLine.make(emoji, Font(this, 16f)).glyphs.size == 1
}

private const val JOINER = 0x200D
private const val PICTURE_SELECTOR = 0xFE0F

/** The font of Windows 11's own controls, or Windows 10's; elsewhere Roboto. */
@OptIn(ExperimentalTextApi::class)
internal fun systemTextFont(): FontFamily {
    for (name in listOf("Segoe UI Variable Text", "Segoe UI")) {
        if (FontMgr.default.matchFamilyStyle(name, FontStyle.NORMAL)?.familyName != name) continue
        return FontFamily(SystemFont(name, FontWeight.Normal), SystemFont(name, FontWeight.SemiBold))
    }
    return dittoFont()
}
