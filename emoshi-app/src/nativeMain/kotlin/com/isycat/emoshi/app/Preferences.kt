package com.isycat.emoshi.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.emoshi.Look
import com.isycat.emoshi.NameSource
import com.isycat.emoshi.OwnShortcut
import com.isycat.emoshi.Settings
import com.isycat.emoshi.SkinTone
import com.isycat.emoshi.Where
import com.isycat.emoshi.picker.PickerStyle

/** What the preferences show and change, and what they ask of the system. */
internal interface Preferences {
    val settings: Settings
    fun change(settings: Settings)

    /** Whether the system took [Settings.keys]: another program may have them. */
    val keysTaken: Boolean

    /** The programs with a window open, by name. */
    fun openPrograms(): List<String>

    /** Calls back with the next keys pressed together, as [Settings.keys] writes them, or null for Escape. */
    fun askKeys(answer: (String?) -> Unit)
    fun stopAskingKeys()

    /** What starting emoshi with the system is called: "Start with Windows". */
    val startLabel: String

    /** Whether emoshi types into other programs here. Where it does not, what is set about that is left out. */
    val types: Boolean

    /** The version that runs, and the one in place for the next start, null where there is none. */
    val version: String
    val pendingVersion: String?

    /** Starts emoshi anew, as the version in place. */
    fun restart()

    /** Ends emoshi, where no tray shows its menu; null where one does. */
    val quit: (() -> Unit)?

    /** The look of the picker's sample for [look]. */
    fun style(look: Look): PickerStyle
}

/** What the preferences' own title bar does to their window. */
internal interface WindowButtons {
    fun move()
    fun minimise()
    fun maximise()
    fun close()
}

internal val PREFERENCES_SIZE = DpSize(664.dp, 644.dp)

internal enum class PreferencesPage(val title: String, val icon: String) {
    General("General", Icons.GENERAL),
    Shortcuts("Shortcuts", Icons.NAMES),
    Places("Apps and sites", Icons.APPS),
}

@Composable
internal fun PreferencesScreen(preferences: Preferences, buttons: WindowButtons?, first: PreferencesPage = PreferencesPage.General) {
    var page by remember { mutableStateOf(first) }
    Column(Modifier.fillMaxSize().background(Ink.window)) {
        if (buttons != null) TitleBar(buttons)
        Row(Modifier.weight(1f)) {
            Column(
                Modifier.width(150.dp).fillMaxHeight().background(Ink.rail).padding(horizontal = 6.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (each in PreferencesPage.entries) {
                    if (each == PreferencesPage.Places && !preferences.types) continue
                    val open = each == page
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (open) Ink.selected else Color.Transparent)
                            .clickable(role = Role.Tab) { page = each }
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(each.icon, if (open) Ink.accent else Ink.quiet, 20)
                        Words(each.title, if (open) Ink.accent else Ink.text)
                    }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(remember(page) { ScrollState(0) }).padding(24.dp, 14.dp, 24.dp, 20.dp)) {
                when (page) {
                    PreferencesPage.General -> General(preferences)
                    PreferencesPage.Shortcuts -> Shortcuts(preferences)
                    PreferencesPage.Places -> Places(preferences)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.General(preferences: Preferences) {
    val settings = preferences.settings
    Heading("Picker", first = true)
    Looks(preferences)
    Choice("Skin tone") {
        for (tone in SkinTone.entries) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (tone == settings.tone) Ink.raised else Color.Transparent)
                    .clickable(role = Role.RadioButton) { preferences.change(settings.copy(tone = tone)) }
                    .semantics { contentDescription = tone.label },
                contentAlignment = Alignment.Center,
            ) {
                BasicText("✋" + tone.modifier, style = Ink.words(Ink.text).copy(fontSize = 17.sp, fontFamily = preferences.style(settings.look).emojiFont), softWrap = false)
            }
        }
    }
    if (preferences.types) Typing(preferences)
    Heading("Startup")
    Switch(preferences.startLabel, settings.startsWithSystem) { preferences.change(settings.copy(startsWithSystem = it)) }
    Heading("Updates")
    Switch(UPDATE_LABEL, settings.updatesItself) { preferences.change(settings.copy(updatesItself = it)) }
    val pending = preferences.pendingVersion
    if (pending == null) {
        Choice("Version") { Words(preferences.version, Ink.quiet) }
    } else {
        Choice("Version $pending is pending, restart to apply") { FilledButton("Restart", onPress = preferences::restart) }
    }
    preferences.quit?.let { quit ->
        Choice("emoshi is running") { FilledButton("Quit", onPress = quit) }
    }
}

internal const val UPDATE_LABEL = "Update automatically"

/** What is set of how emoshi works in other programs. */
@Composable
private fun Typing(preferences: Preferences) {
    val settings = preferences.settings
    Choice("Open the picker") { KeysButton(preferences) }
    Switch("Open it with Win + . too", settings.takesWinPeriod) { preferences.change(settings.copy(takesWinPeriod = it)) }
    Heading("While typing")
    Switch("Suggest emoji", settings.suggests) { preferences.change(settings.copy(suggests = it)) }
    Switch("Replace a finished :shortcut:", settings.finishes) { preferences.change(settings.copy(finishes = it)) }
    Switch("Replace :) and <3", settings.replacesSmileys) { preferences.change(settings.copy(replacesSmileys = it)) }
}

internal val Look.label get() = if (this == Look.Windows) "Windows" else "ditto"

/** The looks to choose from, each with a sample. */
@Composable
private fun Looks(preferences: Preferences) {
    val settings = preferences.settings
    Row(Modifier.padding(top = 2.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (look in Look.entries) {
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.card)
                    .then(if (look == settings.look) Modifier.border(2.dp, Ink.accent, RoundedCornerShape(14.dp)) else Modifier)
                    .clickable(role = Role.RadioButton) { preferences.change(settings.copy(look = look)) }
                    .padding(start = 10.dp, top = 14.dp, end = 10.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Sample(preferences.style(look))
                BasicText(
                    look.label,
                    style = Ink.words(Ink.text).copy(fontWeight = FontWeight.Medium, lineHeight = 16.sp),
                )
            }
        }
    }
}

@Composable
private fun KeysButton(preferences: Preferences) {
    var asking by remember { mutableStateOf(false) }
    val settings = preferences.settings
    Box(
        Modifier
            .widthIn(min = 140.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (asking) Ink.selected else Ink.field)
            .clickable(role = Role.Button) {
                asking = !asking
                if (asking) {
                    preferences.askKeys { keys ->
                        asking = false
                        if (keys != null) preferences.change(preferences.settings.copy(keys = keys))
                    }
                } else {
                    preferences.stopAskingKeys()
                }
            }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Words(if (asking) "Press keys" else settings.keys, if (!asking && preferences.keysTaken) Ink.wrong else Ink.text)
    }
}

private val SkinTone.label get() = when (this) {
    SkinTone.MediumLight -> "Medium light"
    SkinTone.MediumDark -> "Medium dark"
    else -> name
}

/** Three suggestions in [style]. */
@Composable
internal fun Sample(style: PickerStyle) {
    val windows = style.look == Look.Windows
    val shape = RoundedCornerShape(if (windows) 8.dp else 16.dp)
    Column(
        Modifier
            .size(150.dp, 116.dp)
            .dropShadow(shape, Shadow(10.dp, Color.Black, offset = DpOffset(0.dp, 3.dp), alpha = .35f))
            .background(style.panel, shape)
            .then(if (windows) Modifier.border(1.dp, style.border, shape) else Modifier)
            .padding(horizontal = if (windows) 5.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (windows) 4.dp else 0.dp, Alignment.CenterVertically),
    ) {
        for ((place, sample) in listOf("🎉" to "tada", "🌮" to "taco", "🚕" to "taxi").withIndex()) {
            val row = RoundedCornerShape(if (windows) 4.dp else 12.dp)
            Box(
                Modifier.fillMaxWidth().height(if (windows) 29.dp else 36.dp).background(if (place == 0) style.selected else Color.Transparent, row),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (windows && place == 0) Box(Modifier.size(3.dp, 16.dp).background(style.accent, RoundedCornerShape(1.5.dp)))
                Row(
                    Modifier.padding(horizontal = if (windows) 11.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val words = Ink.words(style.text).copy(fontSize = 14.sp, fontFamily = style.textFont)
                    Box(Modifier.width(if (windows) 18.dp else 20.dp), contentAlignment = Alignment.Center) {
                        BasicText(sample.first, style = words.copy(fontSize = if (windows) 14.4.sp else 16.sp, fontFamily = style.emojiFont), softWrap = false)
                    }
                    BasicText(
                        buildAnnotatedString {
                            withStyle(SpanStyle(style.match, fontWeight = if (windows) FontWeight.SemiBold else FontWeight.Medium)) { append("ta") }
                            append(sample.second.removePrefix("ta"))
                        },
                        style = words, maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Shortcuts(preferences: Preferences) {
    val settings = preferences.settings
    Heading("Names from", first = true)
    for (source in NameSource.entries) {
        Switch(source.name, source in settings.names) { on ->
            preferences.change(settings.copy(names = if (on) settings.names + source else settings.names - source))
        }
    }
    Heading("Your shortcuts")
    for (own in settings.own) {
        Row(Modifier.heightIn(min = 36.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(":${own.name}:", Ink.accent, Modifier.width(110.dp))
            Words(own.text.replace('\n', ' '), modifier = Modifier.weight(1f))
            RemoveButton("Delete :${own.name}:") { preferences.change(settings.copy(own = settings.own - own)) }
        }
    }
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    val made = OwnShortcut(OwnShortcut.nameOf(name), text)
    val whole = made.name.isNotEmpty() && text.isNotBlank()
    fun add() {
        if (!whole) return
        preferences.change(settings.copy(own = settings.own.filter { it.name != made.name } + made))
        name = ""
        text = ""
    }
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(name, { name = it }, "Name", Modifier.width(110.dp), onEnter = ::add)
        Field(text, { text = it }, "Emoji or text", Modifier.weight(1f), onEnter = ::add)
        FilledButton("Add", enabled = whole, onPress = ::add)
    }
}

@Composable
private fun ColumnScope.Places(preferences: Preferences) {
    val settings = preferences.settings
    val where = settings.where
    fun change(where: Where) = preferences.change(settings.copy(where = where))
    Heading("Works", first = true)
    Row(Modifier.height(40.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (everywhere in listOf(true, false)) {
            val on = everywhere == where.everywhere
            val shape = when {
                on -> RoundedCornerShape(15.dp)
                everywhere -> RoundedCornerShape(15.dp, 6.dp, 6.dp, 15.dp)
                else -> RoundedCornerShape(6.dp, 15.dp, 15.dp, 6.dp)
            }
            Box(
                Modifier
                    .height(30.dp)
                    .clip(shape)
                    .background(if (on) Ink.accent else Ink.off)
                    .clickable(role = Role.RadioButton) { change(where.copy(everywhere = everywhere)) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Words(if (everywhere) "Everywhere" else "Only where I choose", if (on) Ink.onAccent else Ink.text, weight = FontWeight.Medium)
            }
        }
    }
    if (where.everywhere) {
        Switch("Stay off where there is a picker already", where.dodges) { change(where.copy(dodges = it)) }
        PlaceList("Never in", where.never, preferences) { change(where.copy(never = it)) }
        PlaceList("Always in", where.always, preferences) { change(where.copy(always = it)) }
    } else {
        PlaceList("Only in", where.only, preferences) { change(where.copy(only = it)) }
    }
}

@Composable
private fun ColumnScope.PlaceList(title: String, places: List<String>, preferences: Preferences, onChange: (List<String>) -> Unit) {
    Heading(title)
    for (place in places) {
        Row(Modifier.heightIn(min = 36.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (Where.isSite(place)) Icons.SITE else Icons.APP, Ink.quiet, 18)
            Words(place, modifier = Modifier.weight(1f))
            RemoveButton("Remove $place") { onChange(places - place) }
        }
    }
    var adding by remember { mutableStateOf(false) }
    if (!adding) {
        Row(
            Modifier
                .padding(top = 4.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(Ink.raised)
                .clickable(role = Role.Button) { adding = true }
                .padding(start = 10.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.ADD, Ink.onRaised, 18)
            Words("Add", Ink.onRaised, weight = FontWeight.Medium)
        }
        return
    }
    val open = remember { preferences.openPrograms() }
    var typed by remember { mutableStateOf("") }
    fun add(place: String) {
        // A site's address may be pasted whole.
        val entry = place.trim().let { if ("://" in it || '/' in it) Where.hostOf(it) ?: it else it }
        if (entry.isNotEmpty()) onChange(places.filterNot { it.equals(entry, ignoreCase = true) } + entry)
        adding = false
    }
    Column(Modifier.padding(top = 4.dp).fillMaxWidth().background(Ink.card, RoundedCornerShape(12.dp)).padding(4.dp)) {
        Field(typed, { typed = it }, "App or site", Modifier.fillMaxWidth().padding(bottom = 2.dp), focused = true, onEnter = { add(typed) }, onEscape = { adding = false })
        for (program in open.filter { program -> places.none { it.equals(program, ignoreCase = true) } && program.contains(typed.trim(), ignoreCase = true) }) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { add(program) }
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.APP, Ink.quiet, 18)
                Words(program)
            }
        }
    }
}

@Composable
internal fun TitleBar(buttons: WindowButtons) {
    Row(
        Modifier.fillMaxWidth().height(36.dp).background(Ink.titleBar).titleBarDrag(buttons).padding(start = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(Mark, null, Modifier.size(18.dp))
        BasicText("emoshi", Modifier.weight(1f), Ink.words(Ink.text).copy(fontWeight = FontWeight.Medium), overflow = TextOverflow.Ellipsis, maxLines = 1)
        Row {
            WindowButton(Icons.MINIMISE, "Minimise", false, buttons::minimise)
            WindowButton(Icons.MAXIMISE, "Maximise", false, buttons::maximise)
            WindowButton(Icons.CLOSE, "Close", true, buttons::close)
        }
    }
}
