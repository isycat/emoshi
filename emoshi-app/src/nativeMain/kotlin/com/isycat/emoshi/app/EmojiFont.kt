package com.isycat.emoshi.app

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.platform.Typeface
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle

/**
 * The system's colour emoji font. Asked for by name: left to find a font for an emoji, Skia may take a symbol font that
 * draws it in one colour.
 */
internal fun systemEmojiFont(): FontFamily {
    for (name in listOf("Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji")) {
        val typeface = FontMgr.default.matchFamilyStyle(name, FontStyle.NORMAL) ?: continue
        if (typeface.familyName == name) return FontFamily(Typeface(typeface))
    }
    return FontFamily.Default
}

/** The font of Windows 11's own controls, or Windows 10's; elsewhere Roboto. */
@OptIn(ExperimentalTextApi::class)
internal fun systemTextFont(): FontFamily {
    for (name in listOf("Segoe UI Variable Text", "Segoe UI")) {
        if (FontMgr.default.matchFamilyStyle(name, FontStyle.NORMAL)?.familyName != name) continue
        return FontFamily(SystemFont(name, FontWeight.Normal), SystemFont(name, FontWeight.SemiBold))
    }
    return dittoFont()
}
