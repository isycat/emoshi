@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.emoshi.Command
import com.isycat.emoshi.Completion
import com.isycat.emoshi.Emoji
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Look
import com.isycat.emoshi.Recents
import com.isycat.emoshi.Settings
import com.isycat.emoshi.Suggestions
import com.isycat.emoshi.picker.EmojiPicker
import com.isycat.emoshi.picker.EmojiPickerSize
import com.isycat.emoshi.picker.MenuItem
import com.isycat.emoshi.picker.PickerMenu
import com.isycat.emoshi.picker.PickerState
import com.isycat.emoshi.picker.PickerStyle
import com.isycat.emoshi.picker.SuggestionList
import com.isycat.emoshi.picker.SuggestionListSize
import kotlin.math.roundToInt
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.windows.GetCursorPos
import platform.windows.POINT

/** A key the full picker is given while it is open. */
internal enum class PickerKey { Up, Down, Left, Right, PageUp, PageDown, NextTab, PreviousTab, Enter, Erase, Escape }

/** What emoshi shows and keeps. The main thread owns it; [KeyThread] follows the keys and tells it what they mean. */
internal class Emoshi(private val report: Report, private val updates: OwnUpdates) : Preferences {
    override var settings by mutableStateOf(Settings.parse(readOwnFile(SETTINGS).orEmpty()))
        private set
    override var keysTaken by mutableStateOf(false)
    override val startLabel get() = "Start with Windows"
    override val types get() = true
    override val version get() = updates.version
    override val pendingVersion get() = updates.pending
    override val quit get() = null

    private var index = EmojiIndex.of(settings.names, settings.own)
    private val recents = Recents(readOwnFile(RECENT)?.lines()?.filter(String::isNotBlank).orEmpty())
    private val styles = Styles()
    private var theme by mutableStateOf(systemTheme())

    private var shown by mutableStateOf<Suggestions?>(null)
    private var picker by mutableStateOf<PickerState?>(null)
    private var caret = IntRect.Zero
    private val overlay = Overlay(style()) { style, framed ->
        picker?.let {
            EmojiPicker(it, ::pick, ::closePicker, style = style, tone = settings.tone, framed = framed, takesFocus = false)
        } ?: shown?.let {
            SuggestionList(it, KeyThread::select, KeyThread::pick, style = style, tone = settings.tone, framed = framed, onMenu = ::askToTurnOff)
        }
    }

    private var menuItems by mutableStateOf(emptyList<MenuItem>())
    private var narrowestMenu by mutableStateOf(0.dp)
    private val menu = lazy {
        Overlay(style()) { style, framed -> PickerMenu(menuItems, style = style, framed = framed, narrowest = narrowestMenu) }
    }

    init {
        MainLoop.onTheme = {
            theme = systemTheme()
            overlay.restyle(style())
        }
        updates.restart = ::restart
        if (readOwnFile(SETTINGS) == null) writeOwnFile(SETTINGS, settings.toString())
        applyToSystem()
    }

    /**
     * Draws both pickers once unseen, then does [then]: the first drawing takes several times as long as the next, and so
     * does one after Windows has put emoshi's memory away.
     */
    fun rehearse(then: () -> Unit = {}) {
        if (overlay.open) return then()
        val style = style()
        picker = PickerState(index, recents.of(index))
        overlay.rehearse(style, EmojiPickerSize.of(style.look))
        onMain {
            if (overlay.open) return@onMain then()
            val items = index.search("sm", 5)
            picker = null
            shown = Suggestions("sm", items, 0)
            overlay.rehearse(style, SuggestionListSize.of(style.look, items.size))
            onMain {
                if (!overlay.open) shown = null
                then()
            }
        }
    }

    /** What [KeyThread] works by. */
    val config: KeyThread.Config get() = KeyThread.Config(settings, index)

    // The suggestions.

    /** A shortcode starts where the person types now: the picker opens there. */
    fun typingStarts() {
        caret = caretOnScreen()
    }

    /** Shows [suggestions], found at a key typed at [typedAt] ([micros]). */
    fun show(suggestions: Suggestions, typedAt: Long) {
        picker = null
        shown = suggestions
        val style = style()
        overlay.show(style, SuggestionListSize.of(style.look, suggestions.items.size), caret.topLeft, { report.showing.record(micros() - typedAt) }) { area, scale, size ->
            // Its names stand under what is typed, but for the emoji before them.
            atCaret(area, scale, size, inset = TEXT_INSET)
        }
    }

    fun hide() {
        overlay.hide()
        shown = null
    }

    fun complete(completion: Completion) {
        completion.command?.let { command -> return insert(completion) { run(command) } }
        insert(completion)
        index.emoji.find { it.toned(settings.tone) == completion.text.trimEnd() }?.let(::used)
    }

    private fun run(command: Command) = when (command) {
        Command.Ignore -> KeyThread.place?.let { place -> Places.nameOf(place) { it?.let(::turnOff) } } ?: Unit
        Command.Preferences -> openPreferences()
    }

    /** Stays off in [entry], a program, site or page, from now on. */
    private fun turnOff(entry: String) = change(settings.copy(where = settings.where.without(entry)))

    private fun used(emoji: Emoji) {
        recents.add(emoji)
        writeOwnFile(RECENT, recents.used.joinToString("\n", postfix = "\n"))
    }

    // The full picker.

    /** Opens the full picker for the key pressed at [pressedAt]. */
    fun openPicker(pressedAt: Long) {
        caret = caretOnScreen()
        picker = PickerState(index, recents.of(index))
        val style = style()
        overlay.show(style, EmojiPickerSize.of(style.look), caret.topLeft, { report.opening.record(micros() - pressedAt) }) { area, scale, size ->
            atCaret(area, scale, size, inset = 0f)
        }
    }

    /** From [KeyThread], which knows it is closed. */
    fun hidePicker() {
        if (picker == null) return
        overlay.hide()
        picker = null
    }

    private fun closePicker() {
        hidePicker()
        KeyThread.pickerClosed()
    }

    private fun pick(emoji: Emoji) {
        closePicker()
        insert(Completion(0, emoji.toned(settings.tone)))
        used(emoji)
    }

    fun typeInPicker(char: Char) {
        picker?.run { ask(query + char) }
    }

    fun press(key: PickerKey) {
        val picker = picker ?: return
        when (key) {
            PickerKey.Up -> picker.move(0, -1)
            PickerKey.Down -> picker.move(0, 1)
            PickerKey.Left -> picker.move(-1, 0)
            PickerKey.Right -> picker.move(1, 0)
            PickerKey.PageUp -> picker.move(0, -PAGE)
            PickerKey.PageDown -> picker.move(0, PAGE)
            PickerKey.NextTab -> picker.turn(1)
            PickerKey.PreviousTab -> picker.turn(-1)
            PickerKey.Enter -> picker.selected?.let(::pick)
            PickerKey.Erase -> picker.ask(picker.query.dropLast(1))
            PickerKey.Escape -> if (picker.query.isEmpty()) closePicker() else picker.ask("")
        }
    }

    // The menus.

    /** The menu of the suggestions, asked with the pointer's other button. */
    private fun askToTurnOff() {
        val place = KeyThread.place ?: return
        Places.nameOf(place) { entry -> if (entry != null && overlay.open && shown != null) askToTurnOff(entry) }
    }

    private fun askToTurnOff(entry: String) {
        val style = style()
        val list = overlay.panel
        openMenu(
            listOf(
                MenuItem("Turn off in $entry") { turnOff(entry) },
                MenuItem("Preferences", ::openPreferences),
            ),
            style, list.topLeft,
        ) { area, scale, size ->
            val at = SuggestionListSize.menuAt
            inside(area, size, list.left + (at.x.value * scale).roundToInt(), list.top + (at.y.value * scale).roundToInt())
        }
        KeyThread.menuOpened()
    }

    /** The preferences; before the first run's questions are answered, those. */
    fun openPreferences() = PreferencesWindow.open(this)

    /** The tray icon's menu, in the ditto apps' look, at the pointer. */
    fun openTrayMenu(paused: Boolean) {
        val pointer = memScoped {
            val at = alloc<POINT>()
            GetCursorPos(at.ptr)
            IntOffset(at.x, at.y)
        }
        openMenu(
            updates.menu() + listOf(
                MenuItem(if (paused) "Resume" else "Pause") { KeyThread.pause(!paused) },
                MenuItem("Preferences", ::openPreferences),
                MenuItem("Quit") { KeyThread.quit() },
            ),
            TRAY_STYLE.copy(textFont = styles.of(Look.Ditto, theme).textFont), pointer, TRAY_MENU_WIDTH.dp,
        ) { area, _, size ->
            // Towards the middle of the screen from wherever the taskbar is.
            inside(area, size, if (pointer.x + size.width > area.right) pointer.x - size.width else pointer.x, if (pointer.y + size.height > area.bottom) pointer.y - size.height else pointer.y)
        }
    }

    private fun openMenu(
        items: List<MenuItem>, style: PickerStyle, near: IntOffset, narrowest: Dp = 0.dp, place: (IntRect, Float, IntSize) -> IntOffset,
    ) {
        menuItems = items.map { item ->
            val choose = item.onChoose ?: return@map item
            MenuItem(item.label) {
                closeMenu()
                hide()
                KeyThread.menuChosen()
                choose()
            }
        }
        narrowestMenu = narrowest
        // The one before may have been of another size.
        menu.value.hide()
        menu.value.show(style, null, near, place = place)
    }

    fun closeMenu() {
        if (menu.isInitialized()) menu.value.hide()
    }

    /** Whether [x], [y] on the screen is on an open menu. Any thread may ask. */
    fun menuHolds(x: Int, y: Int) = menu.isInitialized() && menu.value.holds(x, y)

    /** Whether [x], [y] on the screen is on the open picker. Any thread may ask. */
    fun pickerHolds(x: Int, y: Int) = overlay.holds(x, y)

    // The preferences.

    override fun change(settings: Settings) {
        val before = this.settings
        if (settings == before) return
        this.settings = settings
        writeOwnFile(SETTINGS, settings.toString())
        if (settings.names != before.names || settings.own != before.own) index = EmojiIndex.of(settings.names, settings.own)
        applyToSystem()
        KeyThread.configure(config)
    }

    /** Has Windows start emoshi, and emoshi follow its updates, as the person said; neither before they were asked. */
    private fun applyToSystem() {
        if (!settings.isSetUp) return
        startWithWindows(settings.startsWithSystem)
        updates.follow(settings.updatesItself)
    }

    override fun restart() {
        updates.restartAtEnd()
        KeyThread.quit()
    }

    override fun openPrograms(): List<String> = Places.open()
    override fun askKeys(answer: (String?) -> Unit) = KeyThread.askKeys(answer)
    override fun stopAskingKeys() = KeyThread.askKeys(null)
    override fun style(look: Look): PickerStyle = styles.of(look, theme)
    private fun style() = style(settings.look)

    /** Closes every window and ends the program. */
    fun end() {
        writeOwnFile("timings.txt", report.toString())
        overlay.close()
        if (menu.isInitialized()) menu.value.close()
        PreferencesWindow.close()
        MainLoop.end()
    }

    /** Under the caret, or over it where the screen ends first. */
    private fun atCaret(area: IntRect, scale: Float, size: IntSize, inset: Float): IntOffset {
        val gap = (GAP * scale).roundToInt()
        val below = caret.bottom + gap
        return inside(area, size, caret.left - (inset * scale).roundToInt(), if (below + size.height <= area.bottom) below else caret.top - gap - size.height)
    }

    private fun inside(area: IntRect, size: IntSize, x: Int, y: Int) = IntOffset(
        x.coerceIn(area.left, maxOf(area.left, area.right - size.width)), y.coerceIn(area.top, maxOf(area.top, area.bottom - size.height)),
    )

    private companion object {
        const val SETTINGS = "settings.txt"
        const val RECENT = "recent.txt"
        const val GAP = 4f

        /** The list starts this far left of the colon. */
        const val TEXT_INSET = 10f
        const val TRAY_MENU_WIDTH = 132

        /** The rows of the grid that show at once, less one to follow by. */
        const val PAGE = 5

        val TRAY_STYLE = PickerStyle.Ditto.copy(shadow = Shadow(28.dp, Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = .45f))
    }
}
