package com.isycat.emoshi.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.emoshi.Look

internal val SETUP_SIZE = DpSize(760.dp, 422.dp)

/**
 * What the first run asks, as the ditto apps' first run does: a question, what its answers mean, and a picture of each. With
 * it, whether emoshi starts with the system and updates itself, so a press on a picture only chooses, and the button at
 * the foot answers. Neither is done before that; closed without it, the next start asks again.
 */
@Composable
internal fun SetupScreen(preferences: Preferences, buttons: WindowButtons?, onClose: () -> Unit) {
    val settings = preferences.settings
    val main = remember { FocusRequester() }
    // The ring is for who goes by the keys.
    var byKeys by remember { mutableStateOf(false) }
    fun done() {
        preferences.change(preferences.settings.copy(isSetUp = true))
        onClose()
    }
    LaunchedEffect(Unit) { main.requestFocus() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Ink.rail)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Tab) byKeys = true
                false
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter -> done()
                    Key.Escape -> onClose()
                    else -> return@onKeyEvent false
                }
                true
            },
    ) {
        Row(Modifier.fillMaxWidth().then(if (buttons != null) Modifier.titleBarDrag(buttons, maximises = false) else Modifier)) {
            Column(Modifier.weight(1f).padding(start = 24.dp, top = 12.dp)) {
                Title("How should the picker look?")
                Text("ditto looks like the ditto apps. Windows looks like Windows 11.", Ink.quiet)
            }
            if (buttons != null) WindowButton(Icons.CLOSE, "Close", true, buttons::close)
        }
        Row(Modifier.padding(start = 24.dp, top = 14.dp, end = 24.dp), Arrangement.spacedBy(8.dp)) {
            for (look in Look.entries) {
                LookCard(preferences, look, look == settings.look, byKeys, Modifier.weight(1f)) { preferences.change(settings.copy(look = look)) }
            }
        }
        Column(Modifier.padding(start = 24.dp, top = 14.dp, end = 24.dp), Arrangement.spacedBy(6.dp)) {
            SwitchRow(preferences.startLabel, settings.startsWithSystem, byKeys) { preferences.change(settings.copy(startsWithSystem = it)) }
            SwitchRow(UPDATE_LABEL, settings.updatesItself, byKeys) { preferences.change(settings.copy(updatesItself = it)) }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.End) {
            MainButton("Start using emoshi", byKeys, Modifier.focusRequester(main), ::done)
        }
    }
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier, Ink.words(Ink.text).copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)

@Composable
private fun Text(text: String, color: Color, weight: FontWeight = FontWeight.Normal) =
    BasicText(text, style = Ink.words(color).copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = weight), maxLines = 1)

/** A picture of [look], and its name. */
@Composable
private fun LookCard(preferences: Preferences, look: Look, chosen: Boolean, byKeys: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .ring(focused && byKeys, 14)
            .clip(shape)
            .background(if (chosen) Ink.chosen else if (hovered) Ink.hover else Color.Transparent)
            .then(if (chosen) Modifier.border(2.dp, Ink.accent, shape) else Modifier)
            .hoverable(interactions)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactions, null, role = Role.RadioButton, onClick = onChoose)
            .semantics { selected = chosen }
            .padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 12.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(150.dp).background(Ink.field, RoundedCornerShape(8.dp)), Alignment.Center) {
            Sample(preferences.style(look))
        }
        Title(look.label, Modifier.padding(horizontal = 6.dp))
    }
}

/** The whole row presses the switch, and only the switch answers. */
@Composable
private fun SwitchRow(label: String, on: Boolean, byKeys: Boolean, onChange: (Boolean) -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactions, null, role = Role.Switch) { onChange(!on) }
            .semantics {
                contentDescription = label
                toggleableState = ToggleableState(on)
            },
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Words(label)
        Box(
            Modifier.ring(focused && byKeys, 14).size(44.dp, 24.dp).background(if (on) Ink.accent else Ink.raised, CircleShape).padding(2.dp),
            if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(20.dp).background(if (on) Ink.card else Ink.text, CircleShape))
        }
    }
}

@Composable
private fun MainButton(label: String, byKeys: Boolean, modifier: Modifier, onPress: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    Box(
        modifier
            .ring(focused && byKeys, 22)
            .height(40.dp)
            .clip(CircleShape)
            .background(Ink.accent)
            .background(if (hovered) Ink.hover else Color.Transparent)
            .hoverable(interactions)
            .clickable(interactions, null, role = Role.Button, onClick = onPress)
            .padding(horizontal = 18.dp),
        Alignment.Center,
    ) {
        Text(label, Ink.onAccent, FontWeight.Medium)
    }
}

/** The line round what has the keys, 2 wide and 2 away. It takes no room. */
private fun Modifier.ring(shown: Boolean, corner: Int) = if (!shown) this else drawBehind {
    val away = 3.dp.toPx()
    drawRoundRect(
        Ink.accent, Offset(-away, -away), Size(size.width + 2 * away, size.height + 2 * away),
        CornerRadius((corner + 1).dp.toPx()), Stroke(2.dp.toPx()),
    )
}
