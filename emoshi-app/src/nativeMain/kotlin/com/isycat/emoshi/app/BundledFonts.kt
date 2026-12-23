package com.isycat.emoshi.app

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import com.isycat.emoshi.picker.PickerStyle

/** Roboto, the ditto apps' font, from the files beside the program; the system's font where they are missing. */
private fun dittoFont(): FontFamily {
    val fonts = listOf("Regular" to FontWeight.Normal, "Medium" to FontWeight.Medium).mapNotNull { (name, weight) ->
        readBesideProgram("Roboto-$name.ttf")?.let { Font("Roboto-$name", it, weight) }
    }
    return if (fonts.isEmpty()) FontFamily.Default else FontFamily(fonts)
}

/** Noto Color Emoji's flags of places, which Windows draws as letters; null where the file is missing. */
private fun flagFont(): FontFamily? = readBesideProgram("NotoColorEmoji-Flags.ttf")?.let { FontFamily(Font("NotoColorEmoji-Flags", it)) }

/** ditto's look with emoshi's fonts. */
internal fun dittoStyle(): PickerStyle {
    val emoji = systemEmojiFont()
    return PickerStyle.Ditto.copy(textFont = dittoFont(), emojiFont = emoji, flagFont = flagFont() ?: emoji)
}

/** The file [name] in the program's own directory; null where there is none. */
internal expect fun readBesideProgram(name: String): ByteArray?
