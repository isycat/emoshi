package com.isycat.emoshi.app

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import com.isycat.emoshi.Look
import com.isycat.emoshi.picker.PickerStyle

/** Roboto, the ditto apps' font, from the files beside the program; the system's font where they are missing. */
internal fun dittoFont(): FontFamily {
    val fonts = listOf("Regular" to FontWeight.Normal, "Medium" to FontWeight.Medium).mapNotNull { (name, weight) ->
        readBesideProgram("Roboto-$name.ttf")?.let { Font("Roboto-$name", it, weight) }
    }
    return if (fonts.isEmpty()) FontFamily.Default else FontFamily(fonts)
}

/** Noto Color Emoji's flags of places, which Windows draws as letters; null where the file is missing. */
private fun flagFont(): FontFamily? = readBesideProgram("NotoColorEmoji-Flags.ttf")?.let { FontFamily(Font("NotoColorEmoji-Flags", it)) }

/** The picker's looks with emoshi's fonts and the system's. */
internal class Styles {
    private val emoji = systemEmojiFont()
    private val flags = flagFont() ?: emoji
    private val words = systemTextFont()
    private val ditto = PickerStyle.Ditto.copy(textFont = dittoFont(), emojiFont = emoji, flagFont = flags)
    private val light = PickerStyle.WindowsLight.copy(textFont = words, emojiFont = emoji, flagFont = flags)
    private val dark = PickerStyle.WindowsDark.copy(textFont = words, emojiFont = emoji, flagFont = flags)

    /** [look]'s style; Windows' own follows whether the system is [dark]. */
    fun of(look: Look, dark: Boolean): PickerStyle = if (look == Look.Ditto) ditto else if (dark) this.dark else light
}

/** The file [name] in the program's own directory; null where there is none. */
internal expect fun readBesideProgram(name: String): ByteArray?
