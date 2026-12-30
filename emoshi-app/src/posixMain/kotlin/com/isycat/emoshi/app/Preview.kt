package com.isycat.emoshi.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Look
import com.isycat.emoshi.OwnShortcut
import com.isycat.emoshi.Recents
import com.isycat.emoshi.Session
import com.isycat.emoshi.Settings
import com.isycat.emoshi.Where
import com.isycat.emoshi.picker.EmojiPicker
import com.isycat.emoshi.picker.EmojiPickerSize
import com.isycat.emoshi.picker.MenuItem
import com.isycat.emoshi.picker.PickerMenu
import com.isycat.emoshi.picker.PickerState
import com.isycat.emoshi.picker.PickerStyle
import com.isycat.emoshi.picker.SuggestionList
import com.isycat.emoshi.picker.SuggestionListSize

/**
 * emoshi's parts in an ordinary window: "picker" if nothing is said, "typing", "menu", "setup", "general", "shortcuts" or "places", then the look
 * ("ditto", "light" or "dark"), then what has been typed, then the accent colour of the person's Windows, as "743E74".
 */
internal fun preview(args: Array<String>) {
    val part = args.getOrElse(0) { "picker" }
    val look = args.getOrElse(1) { "ditto" }
    val typed = args.getOrElse(2) { if (part == "typing") "smi" else "" }
    val styles = Styles()
    val accent = args.getOrNull(3)?.let { Color(0xFF000000 or it.hexToLong()) }
    val style = styles.of(if (look == "ditto") Look.Ditto else Look.Windows, Theme(dark = look == "dark", accent))
    val page = PreferencesPage.entries.find { it.name.equals(part, ignoreCase = true) }
    if (part == "setup") {
        showWindow(SETUP_SIZE) { close -> SetupScreen(remember { SamplePreferences(styles) }, null, close) }
    } else if (page != null) {
        showWindow(PREFERENCES_SIZE) { PreferencesScreen(remember { SamplePreferences(styles) }, NoButtons, page) }
    } else {
        val size = if (part == "picker") EmojiPickerSize.of(style.look) else DpSize(304.dp, 260.dp)
        showWindow(DpSize(size.width + 48.dp, size.height + 48.dp)) { close ->
            Box(Modifier.fillMaxSize().background(if (look == "light") Color(0xFFF3F3F3) else Color(0xFF111118)).padding(24.dp)) {
                when (part) {
                    "picker" -> {
                        val state = remember { PickerState(EmojiIndex.standard, Recents().of(EmojiIndex.standard)).apply { ask(typed) } }
                        EmojiPicker(state, onPick = { close() }, onClose = close, style = style)
                    }
                    else -> TypingPreview(":$typed", style, menu = part == "menu", onPick = close)
                }
            }
        }
    }
}

/** Shows [content] in a window of the system's own, [size] large, until it is closed. [content] is given what closes it. */
internal expect fun showWindow(size: DpSize, content: @Composable (close: () -> Unit) -> Unit)

@Composable
private fun TypingPreview(typed: String, style: PickerStyle, menu: Boolean, onPick: () -> Unit) {
    val session = remember { Session(EmojiIndex.standard).apply { takesCommands = true; for (char in if (menu) ":ta" else typed) type(char) } }
    var suggestions by remember { mutableStateOf(session.suggestions) }
    suggestions?.let { shown ->
        SuggestionList(
            shown,
            onSelect = {
                session.select(it)
                suggestions = session.suggestions
            },
            onPick = { onPick() },
            style = style,
        )
    }
    if (menu) {
        val at = SuggestionListSize.menuAt
        PickerMenu(listOf(MenuItem("Turn off in Notepad") {}, MenuItem("Preferences") {}), Modifier.offset(at.x, at.y), style)
    }
}

/** What the mocks show chosen. */
private val SAMPLE = Settings(
    own = listOf(OwnShortcut("shrug", "¯\\_(ツ)_/¯"), OwnShortcut("lgtm", "Looks good to me 👍"), OwnShortcut("ship", "🚀")),
    where = Where(never = listOf("Windows Terminal", "figma.com"), always = listOf("Microsoft Teams"), only = listOf("Notepad")),
)

private class SamplePreferences(private val styles: Styles) : Preferences {
    override var settings by mutableStateOf(SAMPLE)
    override val keysTaken = false
    override val startLabel = "Start with Windows"
    override val types = true
    override val version = "1.0.0"
    override val pendingVersion = "1.1.0"
    override val quit = null
    override fun restart() = Unit
    override fun change(settings: Settings) {
        this.settings = settings
    }
    override fun openPrograms() = listOf("Google Chrome", "Notepad", "Windows Terminal")
    override fun askKeys(answer: (String?) -> Unit) = Unit
    override fun stopAskingKeys() = Unit
    override fun style(look: Look) = styles.of(look, Theme(dark = false))
}

private object NoButtons : WindowButtons {
    override fun move() = Unit
    override fun minimise() = Unit
    override fun maximise() = Unit
    override fun close() = Unit
}
