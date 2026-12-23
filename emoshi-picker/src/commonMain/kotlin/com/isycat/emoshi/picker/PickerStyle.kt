package com.isycat.emoshi.picker

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The picker's colours, shapes and fonts. */
@Immutable
data class PickerStyle(
    val panel: Color,
    val text: Color,
    val match: Color,
    val selected: Color,
    val panelCorner: Dp,
    val rowCorner: Dp,
    val textFont: FontFamily = FontFamily.Default,
    val emojiFont: FontFamily = FontFamily.Default,
    /** For the flags of places, which not every emoji font has. */
    val flagFont: FontFamily = emojiFont,
) {
    companion object {
        /** The ditto apps' look. */
        val Ditto = PickerStyle(
            panel = Color(0xFF1D1C28),
            text = Color(0xFFECEBF5),
            match = Color(0xFFBCB1F1),
            selected = Color(0xFF322E63),
            panelCorner = 16.dp,
            rowCorner = 12.dp,
        )
    }
}
