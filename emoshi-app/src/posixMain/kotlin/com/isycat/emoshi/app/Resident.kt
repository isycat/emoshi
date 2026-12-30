package com.isycat.emoshi.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Look
import com.isycat.emoshi.Recents
import com.isycat.emoshi.Settings
import com.isycat.emoshi.picker.EmojiPicker
import com.isycat.emoshi.picker.EmojiPickerSize
import com.isycat.emoshi.picker.MenuItem
import com.isycat.emoshi.picker.PickerState
import toolkit.files.Disk
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.userHome

/** What the system does for emoshi: its tray, its windows, and starting emoshi with the person's session. The main thread owns it. */
internal interface Desktop {
    val startLabel: String

    /** Whether a tray shows emoshi's menu. */
    val hasTray: Boolean

    /** Has the system start emoshi as the person signs in, or no longer. */
    fun startAtLogin(on: Boolean)

    /** Shows [content] in emoshi's one window, in front, in place of what it showed. */
    fun open(size: DpSize, content: @Composable () -> Unit)
    fun closeWindow()

    /** The menu says something else now ([Resident.menu]). */
    fun menuChanged()

    /** Ends the program. */
    fun end()
}

/** Runs what [make] makes until it ends; returns at once where emoshi runs already, which then comes to the front. */
internal expect fun runDesktop(make: (Desktop) -> Resident)

/** emoshi on a system where it does not type into other programs yet: its tray, preferences and updates, and the picker to look at. */
internal class Resident(private val desktop: Desktop, private val updates: OwnUpdates) : Preferences {
    override var settings by mutableStateOf(readOwnFile(SETTINGS)?.let(Settings::parse) ?: Settings(look = Look.Ditto))
        private set
    override val keysTaken get() = false
    override val startLabel get() = desktop.startLabel
    override val types get() = false
    override val version get() = updates.version
    override val pendingVersion get() = updates.pending
    override val quit: (() -> Unit)? get() = if (desktop.hasTray) null else desktop::end

    private val styles by lazy(::Styles)

    init {
        updates.onPending = desktop::menuChanged
        updates.restart = ::restart
        applyToSystem()
    }

    /** Once the system is ready for windows. */
    fun started() {
        if (!settings.isSetUp) openPreferences()
    }

    fun menu(): List<MenuItem> = updates.menu() + listOf(
        MenuItem("Open picker", ::openPicker),
        MenuItem("Preferences", ::openPreferences),
        MenuItem("Quit", desktop::end),
    )

    /** The preferences; before the first run's questions are answered, those. */
    fun openPreferences() {
        if (settings.isSetUp) {
            desktop.open(PREFERENCES_SIZE) { PreferencesScreen(this, null) }
        } else {
            desktop.open(SETUP_SIZE) { SetupScreen(this, null, onClose = desktop::closeWindow) }
        }
    }

    private fun openPicker() {
        val style = style(settings.look)
        val size = EmojiPickerSize.of(style.look)
        desktop.open(DpSize(size.width + 48.dp, size.height + 48.dp)) {
            val picker = remember { EmojiIndex.of(settings.names, settings.own).let { PickerState(it, Recents().of(it)) } }
            Box(Modifier.fillMaxSize().background(Ink.window).padding(24.dp)) {
                EmojiPicker(picker, onPick = { desktop.closeWindow() }, onClose = desktop::closeWindow, style = style, tone = settings.tone)
            }
        }
    }

    override fun change(settings: Settings) {
        if (settings == this.settings) return
        this.settings = settings
        writeOwnFile(SETTINGS, settings.toString())
        applyToSystem()
    }

    /** Has the system start emoshi, and emoshi follow its updates, as the person said; neither before they were asked. */
    private fun applyToSystem() {
        if (!settings.isSetUp) return
        desktop.startAtLogin(settings.startsWithSystem)
        updates.follow(settings.updatesItself)
    }

    override fun restart() {
        updates.restartAtEnd()
        desktop.end()
    }

    override fun openPrograms(): List<String> = emptyList()
    override fun askKeys(answer: (String?) -> Unit) = Unit
    override fun stopAskingKeys() = Unit
    override fun style(look: Look) = styles.of(look, Theme(dark = true))

    private companion object {
        const val SETTINGS = "settings.txt"
    }
}

private fun ownFile(name: String): FilePath? = userHome()?.resolve(".emoshi/$name")

internal actual fun readOwnFile(name: String): String? =
    ownFile(name)?.takeIf { Disk.kind(it) == FileKind.FILE }?.let { runCatching { Disk.read(it).decodeToString() }.getOrNull() }

internal actual fun writeOwnFile(name: String, text: String) {
    ownFile(name)?.let { writeFile(it, text) }
}

/** Has [file] hold [text], or be gone where that is null; what holds it already is left alone. */
internal fun writeFile(file: FilePath, text: String?) {
    runCatching {
        val old = if (Disk.kind(file) == FileKind.FILE) Disk.read(file).decodeToString() else null
        if (old == text) return
        if (text == null) return Disk.delete(file)
        file.parent?.let(Disk::makeDirectories)
        Disk.write(file, text.encodeToByteArray())
    }
}
