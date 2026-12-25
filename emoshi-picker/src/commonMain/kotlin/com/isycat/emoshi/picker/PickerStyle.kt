package com.isycat.emoshi.picker

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.isycat.emoshi.Emoji
import com.isycat.emoshi.Look

/** The picker's colours and fonts; its shapes and sizes follow its [look]. */
@Immutable
data class PickerStyle(
    val look: Look,
    val panel: Color,
    /** Round the panel; unspecified where there is none. */
    val border: Color,
    val text: Color,
    val quietText: Color,
    val placeholder: Color,
    /** What was typed, in a shortcode offered for it. */
    val match: Color,
    val selected: Color,
    /** The mark at a selected row's start, and round a selected emoji. */
    val accent: Color,
    /** Behind the selected emoji of the full picker. */
    val selectedEmoji: Color,
    /** Behind a row or a tab under the pointer. */
    val hovered: Color,
    val openTab: Color,
    val openTabIcon: Color,
    val tabIcon: Color,
    val field: Color,
    val fieldBorder: Color,
    val scrollbar: Color,
    val shadow: Shadow,
    val textFont: FontFamily = FontFamily.Default,
    val emojiFont: FontFamily = FontFamily.Default,
    /** For the emoji that [emojiFont] lacks, as [lacks] tells: the flags of places, on Windows, and the newest. */
    val otherEmojiFont: FontFamily = emojiFont,
    val lacks: (Emoji) -> Boolean = Emoji::isPlaceFlag,
) {
    internal fun fontOf(emoji: Emoji): FontFamily = when {
        emoji.group == null -> textFont
        lacks(emoji) -> otherEmojiFont
        else -> emojiFont
    }

    companion object {
        /** The ditto apps' look. */
        val Ditto = PickerStyle(
            look = Look.Ditto,
            panel = Color(0xFF1D1C28),
            border = Color.Unspecified,
            text = Color(0xFFECEBF5),
            quietText = Color(0xFFA9A7C1),
            placeholder = Color(0xFFA9A7C1),
            match = Color(0xFFBCB1F1),
            selected = Color(0xFF322E63),
            accent = Color(0xFFBCB1F1),
            selectedEmoji = Color(0xFF322E63),
            hovered = Color(0xFF2B2A3A),
            openTab = Color(0xFF37364B),
            openTabIcon = Color(0xFFE4DDFF),
            tabIcon = Color(0xFFA9A7C1),
            field = Color(0xFF2B2A3A),
            fieldBorder = Color.Unspecified,
            scrollbar = Color(0xFF4A4860),
            shadow = Shadow(radius = 28.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = 0.5f),
        )

        // Windows 11's own, from WinUI's CommonStyles and Materials.

        val WindowsLight = PickerStyle(
            look = Look.Windows,
            panel = Color(0xFFF9F9F9),
            border = Color.Black.copy(alpha = .059f),
            text = Color.Black.copy(alpha = .894f),
            quietText = Color.Black.copy(alpha = .62f),
            placeholder = Color.Black.copy(alpha = .447f),
            match = Color.Black.copy(alpha = .894f),
            selected = Color.Black.copy(alpha = .035f),
            accent = Color(0xFF0067C0),
            selectedEmoji = Color.Black.copy(alpha = .024f),
            hovered = Color.Black.copy(alpha = .035f),
            openTab = Color.Transparent,
            openTabIcon = Color.Black.copy(alpha = .894f),
            tabIcon = Color.Black.copy(alpha = .894f),
            field = Color.White,
            fieldBorder = Color.Black.copy(alpha = .059f),
            scrollbar = Color.Black.copy(alpha = .447f),
            shadow = Shadow(radius = 16.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = 0.14f),
        )

        val WindowsDark = PickerStyle(
            look = Look.Windows,
            panel = Color(0xFF2C2C2C),
            border = Color.Black.copy(alpha = .2f),
            text = Color.White,
            quietText = Color.White.copy(alpha = .773f),
            placeholder = Color.White.copy(alpha = .529f),
            match = Color.White,
            selected = Color.White.copy(alpha = .059f),
            accent = Color(0xFF4CC2FF),
            selectedEmoji = Color.White.copy(alpha = .039f),
            hovered = Color.White.copy(alpha = .059f),
            openTab = Color.Transparent,
            openTabIcon = Color.White,
            tabIcon = Color.White,
            field = Color(0xFF1E1E1E).copy(alpha = .7f),
            fieldBorder = Color.White.copy(alpha = .07f),
            scrollbar = Color.White.copy(alpha = .545f),
            shadow = Shadow(radius = 16.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = 0.26f),
        )
    }
}
