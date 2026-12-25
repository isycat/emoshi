package com.isycat.emoshi.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.Typeface
import com.isycat.emoshi.Emoji
import com.isycat.emoshi.Look
import com.isycat.emoshi.picker.PickerStyle

/** Roboto, the ditto apps' font, from the files beside the program; the system's font where they are missing. */
internal fun dittoFont(): FontFamily {
    val fonts = listOf("Regular" to FontWeight.Normal, "Medium" to FontWeight.Medium).mapNotNull { (name, weight) ->
        readBesideProgram("Roboto-$name.ttf")?.let { Font("Roboto-$name", it, weight) }
    }
    return if (fonts.isEmpty()) FontFamily.Default else FontFamily(fonts)
}

/**
 * Noto Color Emoji's flags of places, which Windows draws as letters, and its emoji newer than Emoji 15.0; null where the
 * file is missing.
 */
private fun otherEmojiFont(): FontFamily? = readBesideProgram("NotoColorEmoji-More.ttf")?.let { FontFamily(Font("NotoColorEmoji-More", it)) }

/** How the person has the system look; [accent] is null where it does not tell. */
internal data class Theme(val dark: Boolean, val accent: Color? = null)

/** The picker's looks with emoshi's fonts and the system's. */
internal class Styles {
    private val system = systemEmojiTypeface()
    private val emoji = system?.let { FontFamily(Typeface(it)) } ?: FontFamily.Default
    private val others = otherEmojiFont()
    private val missing = HashMap<Emoji, Boolean>()
    private val lacks = { emoji: Emoji ->
        others != null && (emoji.isPlaceFlag || emoji.isNew && missing.getOrPut(emoji) { system?.draws(emoji.text) != true })
    }
    private val words = systemTextFont()
    private val ditto = PickerStyle.Ditto.copy(textFont = dittoFont(), emojiFont = emoji, otherEmojiFont = others ?: emoji, lacks = lacks)
    private var light = PickerStyle.WindowsLight.copy(textFont = words, emojiFont = emoji, otherEmojiFont = others ?: emoji, lacks = lacks)
    private var dark = PickerStyle.WindowsDark.copy(textFont = words, emojiFont = emoji, otherEmojiFont = others ?: emoji, lacks = lacks)

    /** [look]'s style; Windows' own follows the person's [theme]. */
    fun of(look: Look, theme: Theme): PickerStyle {
        if (look == Look.Ditto) return ditto
        val style = if (theme.dark) dark else light
        if (theme.accent == null || theme.accent == style.accent) return style
        return style.copy(accent = theme.accent).also { if (theme.dark) dark = it else light = it }
    }
}

/** The file [name] in the program's own directory; null where there is none. */
internal expect fun readBesideProgram(name: String): ByteArray?
