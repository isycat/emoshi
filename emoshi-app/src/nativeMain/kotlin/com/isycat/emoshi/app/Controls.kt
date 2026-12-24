package com.isycat.emoshi.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.emoshi.Completion
import org.jetbrains.skia.BreakIterator

/** The preferences' colours and words, the ditto apps'. */
internal object Ink {
    val window = Color(0xFF111118)
    val titleBar = Color(0xFF1F2026)
    val rail = Color(0xFF15151D)
    val card = Color(0xFF242330)
    val field = Color(0xFF0D0C13)
    val off = Color(0xFF2B2A3A)
    val raised = Color(0xFF37364B)
    val onRaised = Color(0xFFE4DDFF)
    val selected = Color(0xFF322E63)
    val outline = Color(0xFF76748D)
    val text = Color(0xFFECEBF5)
    val quiet = Color(0xFFA9A7C1)
    val accent = Color(0xFFBCB1F1)
    val onAccent = Color(0xFF1F1650)
    val wrong = Color(0xFFF2B8B5)

    private val font by lazy(::dittoFont)

    fun words(color: Color) = TextStyle(
        color = color, fontSize = 13.sp, lineHeight = 20.sp, fontFamily = font,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}

@Composable
internal fun Words(text: String, color: Color = Ink.text, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal) {
    BasicText(text, modifier, Ink.words(color).copy(fontWeight = weight), overflow = TextOverflow.Ellipsis, maxLines = 1)
}

@Composable
internal fun Heading(text: String, first: Boolean = false) {
    Words(text, Ink.accent, Modifier.padding(top = if (first) 0.dp else 20.dp, bottom = 4.dp), FontWeight.Medium)
}

/** A setting: its [label], and what chooses it. */
@Composable
internal fun Choice(label: String, control: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 3.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Words(label, modifier = Modifier.weight(1f))
        Row(content = control)
    }
}

@Composable
internal fun Switch(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Choice(label) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .size(46.dp, 28.dp)
            .clip(shape)
            .background(if (on) Ink.accent else Ink.off)
            .border(2.dp, if (on) Ink.accent else Ink.outline, shape)
            .clickable(role = Role.Switch) { onChange(!on) }
            .semantics {
                contentDescription = label
                toggleableState = ToggleableState(on)
            },
    ) {
        val side = if (on) 20.dp else 16.dp
        Box(Modifier.offset(if (on) 20.dp else 6.dp, if (on) 4.dp else 6.dp).size(side).background(if (on) Ink.onAccent else Ink.quiet, CircleShape))
    }
}

/** The field of emoshi's own that has the focus: it is handed completions, which other programs are typed. */
internal object OwnField {
    var focused: ((Completion) -> Unit)? = null
}

@Composable
internal fun Field(
    text: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    onEnter: () -> Unit = {},
    onEscape: () -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    if (focused) LaunchedEffect(Unit) { focus.requestFocus() }
    // Where the caret is, which a completion goes in at.
    var value by remember { mutableStateOf(TextFieldValue(text)) }
    if (value.text != text) value = TextFieldValue(text, TextRange(text.length))
    val change by rememberUpdatedState(onChange)
    val take = remember {
        { completion: Completion ->
            val caret = value.selection.min
            val before = value.text.take(caret).dropLast(completion.erase).let { if (completion.eraseCluster) it.withoutLastEmoji() else it }
            value = TextFieldValue(before + completion.text + value.text.drop(value.selection.max), TextRange(before.length + completion.text.length))
            change(value.text)
        }
    }
    DisposableEffect(Unit) { onDispose { if (OwnField.focused === take) OwnField.focused = null } }
    BasicTextField(
        value,
        {
            value = it
            if (it.text != text) onChange(it.text)
        },
        modifier
            .onFocusChanged {
                if (it.isFocused) OwnField.focused = take else if (OwnField.focused === take) OwnField.focused = null
            }
            .height(32.dp)
            .background(Ink.field, RoundedCornerShape(8.dp))
            .focusRequester(focus)
            .semantics { contentDescription = placeholder }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter -> onEnter()
                    Key.Escape -> onEscape()
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
        textStyle = Ink.words(Ink.text),
        singleLine = true,
        cursorBrush = SolidColor(Ink.text),
        decorationBox = { field ->
            Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Words(placeholder, Ink.quiet)
                field()
            }
        },
    )
}

/** Without the last character as it shows, of however many it is made. */
private fun String.withoutLastEmoji(): String {
    val characters = BreakIterator.makeCharacterInstance()
    characters.setText(this)
    return take(characters.preceding(length).coerceAtLeast(0))
}

@Composable
internal fun RemoveButton(label: String, onRemove: () -> Unit) {
    Box(
        Modifier.size(28.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRemove).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.REMOVE, Ink.quiet, 18)
    }
}

/** One of Material's icons, [side] across. */
@Composable
internal fun Icon(path: String, color: Color, side: Int) {
    val icon = remember(path) {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 960f, viewportHeight = 960f)
            .group(translationY = 960f) { addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black)) }
            .build()
    }
    Image(rememberVectorPainter(icon), null, Modifier.size(side.dp), colorFilter = ColorFilter.tint(color))
}

@Composable
internal fun WindowButton(path: String, label: String, closes: Boolean, onPress: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val icon = remember(path) {
        ImageVector.Builder(defaultWidth = 10.dp, defaultHeight = 10.dp, viewportWidth = 10f, viewportHeight = 10f)
            .addPath(PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1f, strokeLineCap = StrokeCap.Butt)
            .build()
    }
    Box(
        Modifier
            .size(46.dp, 36.dp)
            // Windows' red for closing.
            .background(if (!hovered) Color.Transparent else if (closes) Color(0xFFC42B1C) else Ink.off)
            .hoverable(interactions)
            .clickable(interactions, null, role = Role.Button, onClick = onPress)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Image(rememberVectorPainter(icon), null, Modifier.size(10.dp), colorFilter = ColorFilter.tint(if (hovered && closes) Color.White else Ink.quiet))
    }
}

/** Moves the window from its title bar; twice pressed, the bar maximises it. */
internal fun Modifier.titleBarDrag(buttons: WindowButtons) = pointerInput(buttons) {
    awaitPointerEventScope {
        var last = 0L
        while (true) {
            val event = awaitPointerEvent()
            // A button on the bar took it.
            if (event.type != PointerEventType.Press || !event.buttons.isPrimaryPressed || event.changes.any { it.isConsumed }) continue
            val at = event.changes.first().uptimeMillis
            if (at - last < viewConfiguration.doubleTapTimeoutMillis) {
                last = 0
                buttons.maximise()
            } else {
                last = at
                buttons.move()
            }
        }
    }
}
