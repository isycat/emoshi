package com.isycat.emoshi.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.emoshi.Emoji
import com.isycat.emoshi.EmojiGroup
import com.isycat.emoshi.EmojiGroup.Activities
import com.isycat.emoshi.EmojiGroup.AnimalsAndNature
import com.isycat.emoshi.EmojiGroup.FoodAndDrink
import com.isycat.emoshi.EmojiGroup.Objects
import com.isycat.emoshi.EmojiGroup.PeopleAndBody
import com.isycat.emoshi.EmojiGroup.SmileysAndEmotion
import com.isycat.emoshi.EmojiGroup.TravelAndPlaces
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Look
import com.isycat.emoshi.SkinTone

/** The full picker's tabs, and the emoji each holds; the first holds those used last. */
enum class PickerTab(val title: String, internal vararg val groups: EmojiGroup) {
    Recent("Recent"),
    Smileys("Smileys and people", SmileysAndEmotion, PeopleAndBody),
    Nature("Animals and nature", AnimalsAndNature),
    Food("Food and drink", FoodAndDrink),
    Travel("Travel and places", TravelAndPlaces),
    Things("Activities and objects", Activities, Objects),
    Symbols("Symbols", EmojiGroup.Symbols),
    Flags("Flags", EmojiGroup.Flags),
}

/** What the full picker shows and has selected. [recent] are the emoji used last. */
@Stable
class PickerState(private val index: EmojiIndex, private val recent: List<Emoji>) {
    var query by mutableStateOf("")
        private set
    var tab by mutableStateOf(PickerTab.Recent)
        private set
    internal var at by mutableStateOf(0)
        private set

    private var pointer: Offset? = null

    /** Whether the pointer itself moved last, rather than the emoji under it, as the picker opened or its list went on. */
    internal var pointed = false
        private set

    internal fun pointerAt(place: Offset) {
        pointed = pointer != null && place != pointer
        pointer = place
    }

    internal class Section(val title: String?, val emoji: List<Emoji>)

    internal val sections: List<Section> by derivedStateOf {
        when {
            query.isNotBlank() -> listOf(Section(null, index.find(query, MOST_FOUND)))
            tab == PickerTab.Recent -> listOf(Section(null, recent), Section(PickerTab.Smileys.title, inTab(PickerTab.Smileys)))
            else -> listOf(Section(null, inTab(tab)))
        }
    }

    private val all: List<Emoji> by derivedStateOf { sections.flatMap { it.emoji } }

    /** The emoji Enter takes; null where nothing is found. */
    val selected: Emoji? get() = all.getOrNull(at)

    private fun inTab(tab: PickerTab) = tab.groups.flatMap(index::inGroup)

    fun ask(query: String) {
        this.query = query
        at = 0
    }

    fun open(tab: PickerTab) {
        this.tab = tab
        ask("")
    }

    /** Opens the tab [by] on from the open one, around the ends. */
    fun turn(by: Int) = open(PickerTab.entries[(tab.ordinal + by).mod(PickerTab.entries.size)])

    fun select(at: Int) {
        if (at in all.indices) this.at = at
    }

    /** Moves the selection [columns] and [rows] on, where there is an emoji. */
    fun move(columns: Int, rows: Int) {
        val to = at + columns + rows * COLUMNS
        // A page past an end goes to that end.
        select(if (rows in -1..1) to else to.coerceIn(0, maxOf(0, all.lastIndex)))
    }

    internal companion object {
        const val COLUMNS = 8
        private const val MOST_FOUND = 96
    }
}

/** The full picker's measures, which a window of its own takes its size from. */
object EmojiPickerSize {
    fun of(look: Look): DpSize = when (look) {
        Look.Ditto -> DpSize(376.dp, 368.dp)
        Look.Windows -> DpSize(346.dp, 334.dp)
    }
}

/**
 * The whole picker: a search field, the groups of emoji and the emoji themselves. [onPick] runs with the emoji pressed or
 * taken with Enter, [onClose] as Escape is pressed.
 *
 * Where [takesFocus], its search field takes the keyboard's focus and its keys. Else the program hands it both, through
 * [state], and the focus stays where it is.
 */
@Composable
fun EmojiPicker(
    state: PickerState,
    onPick: (Emoji) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    style: PickerStyle = PickerStyle.Ditto,
    tone: SkinTone = SkinTone.Default,
    framed: Boolean = true,
    takesFocus: Boolean = true,
) {
    val windows = style.windows
    Column(
        modifier
            .panel(style, if (windows) 8.dp else 28.dp, framed)
            .size(EmojiPickerSize.of(style.look))
            // Windows' border stands inside its panel's edge.
            .padding(if (windows) 1.dp else 0.dp)
            .padding(start = 12.dp, top = 12.dp)
            .pointerInput(state) {
                awaitPointerEventScope { while (true) state.pointerAt(awaitPointerEvent(PointerEventPass.Initial).changes.first().position) }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown -> state.move(0, 1)
                    Key.DirectionUp -> state.move(0, -1)
                    // In words being searched for they move the caret.
                    Key.DirectionRight -> if (state.query.isEmpty()) state.move(1, 0) else return@onPreviewKeyEvent false
                    Key.DirectionLeft -> if (state.query.isEmpty()) state.move(-1, 0) else return@onPreviewKeyEvent false
                    Key.Enter, Key.NumPadEnter -> state.selected?.let(onPick)
                    Key.Escape -> if (state.query.isEmpty()) onClose() else state.ask("")
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
    ) {
        SearchField(state, style, takesFocus)
        Row(Modifier.padding(top = if (windows) 4.dp else 8.dp, bottom = 4.dp)) {
            for (tab in PickerTab.entries) Tab(tab, state.query.isEmpty() && tab == state.tab, style) { state.open(tab) }
        }
        EmojiGrid(state, onPick, style, tone, Modifier.fillMaxWidth().height(if (windows) 240.dp else 256.dp))
    }
}

@Composable
private fun SearchField(state: PickerState, style: PickerStyle, takesFocus: Boolean) {
    val windows = style.windows
    val shape = RoundedCornerShape(if (windows) 4.dp else 24.dp)
    val text = if (windows) style.words(14, 20) else style.words(16, 24)
    Row(
        Modifier
            .padding(end = 12.dp)
            .fillMaxWidth()
            .height(if (windows) 32.dp else 48.dp)
            .clip(shape)
            .background(style.field)
            .then(if (windows) Modifier.border(1.dp, style.fieldBorder, shape).underline(style) else Modifier)
            .padding(start = if (windows) 10.dp else 16.dp, end = if (windows) 10.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(if (windows) 0.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!windows) Icon(MaterialPaths.SEARCH, style, style.text, Modifier.size(22.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.query.isEmpty()) BasicText("Search emoji", style = text.copy(color = style.placeholder), maxLines = 1)
            if (takesFocus) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(
                    state.query, state::ask, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search emoji" },
                    textStyle = text, singleLine = true, cursorBrush = SolidColor(style.text),
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(state.query, Modifier.weight(1f, fill = false), text, overflow = TextOverflow.StartEllipsis, maxLines = 1)
                    Box(Modifier.size(1.dp, if (windows) 16.dp else 20.dp).background(style.text))
                }
            }
        }
        if (windows) {
            Icon(FluentPaths.SEARCH, style, style.quietText, Modifier.size(14.dp))
        } else {
            BasicText(
                state.selected?.toString().orEmpty(), Modifier.widthIn(max = 150.dp),
                style.words(14, 20, style.match),
                overflow = TextOverflow.Ellipsis, maxLines = 1,
            )
        }
    }
}

/** The accent along the bottom of a Windows text field that has the focus. */
private fun Modifier.underline(style: PickerStyle) = drawBehind {
    val thick = 2.dp.toPx()
    drawRect(style.accent, Offset(0f, size.height - thick), Size(size.width, thick))
}

@Composable
private fun Tab(tab: PickerTab, open: Boolean, style: PickerStyle, onOpen: () -> Unit) {
    val windows = style.windows
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box(
        Modifier
            .size(if (windows) 40.dp else 44.dp, if (windows) 36.dp else 40.dp)
            .hoverable(interactions)
            .clickable(interactions, null, role = Role.Tab, onClick = onOpen)
            .semantics {
                contentDescription = tab.title
                selected = open
            },
        contentAlignment = Alignment.Center,
    ) {
        if (windows) {
            Icon(FluentPaths.tabs[tab.ordinal], style, style.tabIcon.copy(alpha = style.tabIcon.alpha * if (hovered) .77f else 1f), Modifier.size(16.dp))
            if (open) {
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).size(16.dp, 3.dp).background(style.accent, RoundedCornerShape(2.dp)))
            }
        } else {
            val behind = if (open) style.openTab else if (hovered) style.hovered else style.hovered.copy(alpha = 0f)
            Box(Modifier.size(40.dp).background(behind, CircleShape))
            val paths = if (open) MaterialPaths.openTabs else MaterialPaths.tabs
            Icon(paths[tab.ordinal], style, if (open) style.openTabIcon else style.tabIcon, Modifier.size(22.dp))
        }
    }
}

/** A line of the grid: a heading, or up to eight emoji from the picker's [first] on. */
private class Line(val heading: String?, val first: Int, val emoji: List<Emoji>)

@Composable
private fun EmojiGrid(state: PickerState, onPick: (Emoji) -> Unit, style: PickerStyle, tone: SkinTone, modifier: Modifier) {
    val windows = style.windows
    val cell = if (windows) 40.dp else 44.dp
    val heading = if (windows) 34.dp else 36.dp
    val sections = state.sections
    val lines = remember(sections) {
        var first = 0
        sections.flatMap { section ->
            val rows = section.emoji.chunked(PickerState.COLUMNS).map { row -> Line(null, first, row).also { first += row.size } }
            if (section.title == null) rows else listOf(Line(section.title, 0, emptyList())) + rows
        }
    }
    if (state.selected == null) {
        BasicText(
            "No emoji found", modifier.padding(top = 32.dp, end = 12.dp),
            style.words(14, 20, style.quietText).copy(textAlign = TextAlign.Center),
        )
        return
    }
    // Another tab or search starts at its top.
    val scroll = remember(lines) { LazyListState() }
    // The pointer selects what it is on; only the keys bring what they select into view.
    LaunchedEffect(lines, state.at) {
        val line = lines.indexOfFirst { it.heading == null && state.at in it.first until it.first + it.emoji.size }
        val layout = scroll.layoutInfo
        val shown = layout.visibleItemsInfo.find { it.index == line }
        when {
            layout.visibleItemsInfo.isEmpty() -> Unit
            shown == null && line < layout.visibleItemsInfo.first().index -> scroll.scrollToItem(line)
            shown == null -> {
                scroll.scrollToItem(line)
                scroll.scroll { scrollBy(scroll.layoutInfo.run { visibleItemsInfo.first().size - viewportEndOffset }.toFloat()) }
            }
            shown.offset < 0 -> scroll.scroll { scrollBy(shown.offset.toFloat()) }
            shown.offset + shown.size > layout.viewportEndOffset ->
                scroll.scroll { scrollBy((shown.offset + shown.size - layout.viewportEndOffset).toFloat()) }
        }
    }
    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize().padding(end = 12.dp), scroll) {
            items(lines) { line ->
                if (line.heading != null) {
                    BasicText(
                        line.heading,
                        Modifier.height(heading).padding(start = if (windows) 8.dp else 10.dp, top = if (windows) 8.dp else 10.dp),
                        style.words(14, 20, if (windows) style.text else style.quietText).copy(fontWeight = style.strong),
                    )
                } else {
                    Row {
                        line.emoji.forEachIndexed { place, emoji ->
                            val at = line.first + place
                            Cell(emoji, at == state.at, { if (state.pointed) state.select(at) }, { onPick(emoji) }, style, tone, Modifier.size(cell))
                        }
                    }
                }
            }
        }
        val heights = with(LocalDensity.current) { lines.map { (if (it.heading == null) cell else heading).toPx() } }
        Scrollbar(scroll, heights, style, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun Cell(
    emoji: Emoji,
    selected: Boolean,
    onSelect: () -> Unit,
    onPick: () -> Unit,
    style: PickerStyle,
    tone: SkinTone,
    modifier: Modifier,
) {
    val windows = style.windows
    val shape = RoundedCornerShape(if (windows) 4.dp else 14.dp)
    val select by rememberUpdatedState(onSelect)
    Box(
        modifier
            .clip(shape)
            .then(if (selected) Modifier.background(style.selectedEmoji) else Modifier)
            .then(if (selected && windows) Modifier.border(2.dp, style.accent, shape) else Modifier)
            .pointerInput(Unit) {
                awaitPointerEventScope { while (true) if (awaitPointerEvent().type == PointerEventType.Move) select() }
            }
            .clickable(null, null, role = Role.Button, onClick = onPick)
            .semantics { contentDescription = emoji.toString() },
        contentAlignment = Alignment.Center,
    ) {
        EmojiPicture(emoji, tone, if (windows) 24 else 28, style)
    }
}

/** How far down lines of these [heights] the list is, as a thin bar that grows under the pointer and can be dragged. */
@Composable
private fun Scrollbar(scroll: LazyListState, heights: List<Float>, style: PickerStyle, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val whole = remember(heights) { heights.sum() }
    Box(
        modifier
            .width(12.dp)
            .fillMaxHeight()
            .hoverable(interactions)
            .pointerInput(scroll, whole) {
                detectVerticalDragGestures { change, by ->
                    change.consume()
                    scroll.dispatchRawDelta(by * whole / size.height)
                }
            }
            .drawBehind {
                if (whole <= size.height) return@drawBehind
                val above = (0 until scroll.firstVisibleItemIndex).sumOf { heights[it].toDouble() }.toFloat() + scroll.firstVisibleItemScrollOffset
                val length = (size.height * size.height / whole).coerceAtLeast(30.dp.toPx())
                val room = (if (hovered) 3.dp else 5.dp).toPx()
                val top = (size.height - length) * (above / (whole - size.height)).coerceIn(0f, 1f)
                drawRoundRect(
                    style.scrollbar, Offset(room, top + room), Size(size.width - room * 2, length - room * 2),
                    CornerRadius(size.width / 2 - room),
                )
            },
    )
}
