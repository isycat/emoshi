package com.isycat.emoshi.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One choice of a [PickerMenu]. */
class MenuItem(val label: String, val onChoose: () -> Unit)

/** A short menu in the picker's look, no narrower than [narrowest]. */
@Composable
fun PickerMenu(
    items: List<MenuItem>,
    modifier: Modifier = Modifier,
    style: PickerStyle = PickerStyle.Ditto,
    framed: Boolean = true,
    narrowest: Dp = 0.dp,
) {
    val windows = style.windows
    Column(
        modifier
            .panel(style, if (windows) 8.dp else 12.dp, framed)
            .width(IntrinsicSize.Max)
            .widthIn(min = narrowest)
            .padding(3.dp),
    ) {
        for (item in items) {
            val interactions = remember { MutableInteractionSource() }
            val hovered by interactions.collectIsHoveredAsState()
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (windows) 33.dp else 30.dp)
                    .padding(if (windows) 2.dp else 0.dp)
                    .clip(RoundedCornerShape(if (windows) 4.dp else 9.dp))
                    .background(if (hovered) style.hovered else style.hovered.copy(alpha = 0f))
                    .hoverable(interactions)
                    .clickable(interactions, null, role = Role.Button, onClick = item.onChoose)
                    .padding(horizontal = if (windows) 11.dp else 12.dp)
                    .padding(bottom = if (windows) 1.dp else 0.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    item.label,
                    style = TextStyle(color = style.text, fontSize = if (windows) 14.sp else 13.sp, lineHeight = 20.sp, fontFamily = style.textFont),
                    softWrap = false,
                    maxLines = 1,
                )
            }
        }
    }
}

object PickerMenuSize {
    /** How high a menu of [items] is; its width follows its words. */
    fun height(style: PickerStyle, items: Int): Dp = (if (style.windows) 33.dp else 30.dp) * items + 6.dp
}
