package com.isycat.emoshi.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.emoshi.Look
import com.isycat.emoshi.SkinTone
import com.isycat.emoshi.Suggestion
import com.isycat.emoshi.Suggestions

/** The suggestions' measures, which a window of their own takes its size from. */
object SuggestionListSize {
    fun of(look: Look, items: Int) = when (look) {
        Look.Ditto -> DpSize(224.dp, 36.dp * items + 8.dp)
        Look.Windows -> DpSize(216.dp, 33.dp * items + 6.dp)
    }

    /** From the list's corner to where the menu asked of it opens. */
    val menuAt = DpOffset(120.dp, 24.dp)
}

/**
 * The emoji offered while a shortcode is typed. [onSelect] runs as the pointer moves onto an item, [onPick] as one is
 * pressed: pressed, not clicked, so the text field never sees its focus asked for. [onMenu] runs at a press of the
 * pointer's other button.
 */
@Composable
fun SuggestionList(
    suggestions: Suggestions,
    onSelect: (Int) -> Unit,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: PickerStyle = PickerStyle.Ditto,
    tone: SkinTone = SkinTone.Default,
    framed: Boolean = true,
    onMenu: () -> Unit = {},
) {
    val windows = style.windows
    Column(
        modifier
            .panel(style, if (windows) 8.dp else 16.dp, framed)
            .width(SuggestionListSize.of(style.look, 0).width)
            .padding(if (windows) 3.dp else 4.dp),
    ) {
        suggestions.items.forEachIndexed { index, item ->
            SuggestionRow(item, index == suggestions.selected, { onSelect(index) }, { onPick(index) }, onMenu, style, tone)
        }
    }
}

@Composable
private fun SuggestionRow(
    item: Suggestion,
    selected: Boolean,
    onSelect: () -> Unit,
    onPick: () -> Unit,
    onMenu: () -> Unit,
    style: PickerStyle,
    tone: SkinTone,
) {
    val windows = style.windows
    val select by rememberUpdatedState(onSelect)
    val pick by rememberUpdatedState(onPick)
    val menu by rememberUpdatedState(onMenu)
    val text = style.words(14, 20).copy(letterSpacing = if (windows) 0.sp else .1.sp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (windows) 33.dp else 36.dp)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Move -> select()
                            PointerEventType.Press -> if (event.buttons.isSecondaryPressed) menu() else pick()
                        }
                    }
                }
            }
            .padding(if (windows) ROW_MARGIN else 0.dp)
            .clip(RoundedCornerShape(if (windows) 4.dp else 12.dp))
            .then(if (selected) Modifier.background(style.selected) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (selected && windows) Box(Modifier.size(3.dp, 16.dp).background(style.accent, RoundedCornerShape(1.5.dp)))
        Row(
            Modifier.padding(horizontal = if (windows) 11.dp else 12.dp).padding(bottom = if (windows) 1.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val side = if (windows) 18 else 20
            // Words of the person's own have no picture: they follow their name, as far as there is room.
            val emoji = item.emoji
            val words = emoji != null && emoji.group == null && emoji.text.length > LONGEST_PICTURE
            item.command?.let {
                Icon((if (windows) FluentPaths.commands else MaterialPaths.commands)[it.ordinal], style, style.quietText, Modifier.size(side.dp))
            }
            if (emoji != null && !words) EmojiPicture(emoji, tone, side, style, Modifier.width(side.dp).wrapContentWidth(unbounded = true))
            BasicText(item.label(style), Modifier.weight(1f, fill = !words), text, overflow = TextOverflow.Ellipsis, maxLines = 1)
            if (emoji != null && words) {
                BasicText(
                    emoji.text.replace('\n', ' '), Modifier.weight(1f), text.copy(color = style.quietText),
                    overflow = TextOverflow.Ellipsis, maxLines = 1,
                )
            }
        }
    }
}

/** The room round each of Windows' rows, half of what stands between two and beside them. */
private val ROW_MARGIN = 2.dp

/** The longest emoji are not much longer than this many characters; words soon are. */
private const val LONGEST_PICTURE = 2

/** The shortcode, what was typed of it picked out. */
private fun Suggestion.label(style: PickerStyle): AnnotatedString = buildAnnotatedString {
    append(shortcode)
    if (!match.isEmpty()) addStyle(SpanStyle(color = style.match, fontWeight = style.strong), match.first, match.last + 1)
}
