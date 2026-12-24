package com.isycat.emoshi.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.emoshi.Emoji
import com.isycat.emoshi.Look
import com.isycat.emoshi.SkinTone

/** How far a panel's shadow reaches round it, which a window of its own leaves room for. */
val PickerStyle.shadowRoom: PaddingValues
    get() = shadow.radius.let { PaddingValues(start = it, top = it - shadow.offset.y, end = it, bottom = it + shadow.offset.y) }

/** Whether this is Windows' look. */
internal val PickerStyle.windows get() = look == Look.Windows

/** The weight of what was typed, and of headings. */
internal val PickerStyle.strong get() = if (windows) FontWeight.SemiBold else FontWeight.Medium

/** Words [size] high in lines of [line], which keep their whole height as CSS's do, where Compose trims the first and last. */
internal fun PickerStyle.words(size: Int, line: Int, color: Color = text) = TextStyle(
    color = color, fontSize = size.sp, lineHeight = line.sp, fontFamily = textFont,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * The panel behind the picker's parts: its shadow, colour, border and round corners. Not [framed] where a window of its
 * own has them from the system.
 */
internal fun Modifier.panel(style: PickerStyle, corner: Dp, framed: Boolean): Modifier {
    if (!framed) return this
    val shape = RoundedCornerShape(corner)
    return dropShadow(shape, style.shadow)
        .background(style.panel, shape)
        .then(if (style.border.isSpecified) Modifier.border(1.dp, style.border, shape) else Modifier)
        .clip(shape)
}

/** [emoji]'s picture, [side] across. Emoji fonts fill their square at about four fifths of it. */
@Composable
internal fun EmojiPicture(emoji: Emoji, tone: SkinTone, side: Int, style: PickerStyle, modifier: Modifier = Modifier) {
    BasicText(
        emoji.toned(tone),
        modifier,
        style.words(side, side).copy(fontSize = (side * .8f).sp, fontFamily = style.fontOf(emoji)),
        softWrap = false,
        maxLines = 1,
    )
}
