package com.isycat.emoshi.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.emoshi.Suggestion
import com.isycat.emoshi.Suggestions

/** The suggestions' measures, which a window of their own takes its size from. */
object SuggestionListSize {
    val width = 224.dp
    internal val row = 36.dp
    internal val padding = 4.dp

    /** How far the shadow reaches round the list, which a window of its own leaves room for. */
    val shadow = PaddingValues(start = 28.dp, top = 20.dp, end = 28.dp, bottom = 36.dp)

    fun of(items: Int) = DpSize(width, row * items + padding * 2)
}

/**
 * The emoji offered while a shortcode is typed. [onSelect] runs as the pointer moves onto an item, [onPick] as one is
 * pressed: pressed, not clicked, so the text field never sees its focus asked for.
 */
@Composable
fun SuggestionList(
    suggestions: Suggestions,
    onSelect: (Int) -> Unit,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: PickerStyle = PickerStyle.Ditto,
) {
    val corner = RoundedCornerShape(style.panelCorner)
    Column(
        modifier
            .dropShadow(corner, ListShadow)
            .background(style.panel, corner)
            .width(SuggestionListSize.width)
            .padding(SuggestionListSize.padding),
    ) {
        suggestions.items.forEachIndexed { index, item ->
            SuggestionRow(item, index == suggestions.selected, { onSelect(index) }, { onPick(index) }, style)
        }
    }
}

private val ListShadow = Shadow(radius = 28.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = 0.5f)

@Composable
private fun SuggestionRow(item: Suggestion, selected: Boolean, onSelect: () -> Unit, onPick: () -> Unit, style: PickerStyle) {
    val select by rememberUpdatedState(onSelect)
    val pick by rememberUpdatedState(onPick)
    val text = TextStyle(color = style.text, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp, fontFamily = style.textFont)
    Row(
        Modifier
            .fillMaxWidth()
            .height(SuggestionListSize.row)
            .clip(RoundedCornerShape(style.rowCorner))
            .then(if (selected) Modifier.background(style.selected) else Modifier)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Move -> select()
                            PointerEventType.Press -> if (!event.buttons.isSecondaryPressed) pick()
                        }
                    }
                }
            }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            item.emoji.text,
            // A 20 dp square, which emoji fonts fill at 16 sp or a little over.
            Modifier.width(20.dp).wrapContentWidth(unbounded = true),
            TextStyle(color = style.text, fontSize = 16.sp, lineHeight = 20.sp, fontFamily = if (item.emoji.isPlaceFlag) style.flagFont else style.emojiFont),
            softWrap = false,
            maxLines = 1,
        )
        BasicText(item.label(style), Modifier.weight(1f), text, overflow = TextOverflow.Ellipsis, maxLines = 1)
    }
}

/** The shortcode, what was typed of it picked out. */
private fun Suggestion.label(style: PickerStyle): AnnotatedString = buildAnnotatedString {
    append(shortcode)
    if (!match.isEmpty()) addStyle(SpanStyle(color = style.match, fontWeight = FontWeight.Medium), match.first, match.last + 1)
}
