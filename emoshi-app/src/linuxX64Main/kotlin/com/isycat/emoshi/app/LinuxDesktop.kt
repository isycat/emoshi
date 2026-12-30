@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.util.DesktopNativeMainThread
import androidx.compose.ui.window.NativeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.runWindows
import androidx.compose.ui.window.windowsAppId
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.execv
import platform.posix.getenv
import platform.posix.link
import platform.posix.pipe
import platform.posix.read
import platform.posix.write
import toolkit.files.FilePath
import toolkit.files.programFile
import toolkit.files.userHome

internal actual fun runDesktop(make: (Desktop) -> Resident) {
    if (!Tray.takeName()) return
    val desktop = LinuxDesktop()
    val app = make(desktop)
    desktop.app = app
    Tray.show(app.menu(), onOpen = app::openPreferences)
    app.started()
    // Without a D-Bus there is neither a tray nor a second start to ask for the window again: it is the program.
    if (!Tray.reachable) app.openPreferences()
    desktop.run(endsWithWindow = !Tray.reachable)
}

private class LinuxDesktop : Desktop {
    lateinit var app: Resident
    private var window: NativeWindow? = null
    private var ending = false

    /** What wakes the main thread while a window is open, which Compose sets as it opens its first. */
    private var wakesWindows: (() -> Unit)? = null
    private val bell = IntArray(2).also { ends -> ends.usePinned { check(pipe(it.addressOf(0)) == 0) { "No pipe to wait on" } } }
    private val ring: () -> Unit = {
        memScoped { write(bell[1], alloc<ByteVar>().ptr, 1u) }
    }

    override val startLabel get() = "Start at login"
    override val hasTray get() = Tray.shown

    override fun open(size: DpSize, content: @Composable () -> Unit) {
        closeWindow()
        windowsAppId = "emoshi"
        Window("emoshi", size, icon = Mark) {
            this@LinuxDesktop.window = window
            content()
        }
        val wakes = wakesWindows ?: DesktopNativeMainThread.wake.also { wakesWindows = it }
        DesktopNativeMainThread.wake = wakes
    }

    // From the loop: the window may be asking for it in the middle of its own work.
    override fun closeWindow() {
        val closed = window ?: return
        window = null
        onMain { if (closed.isOpen) closed.close() }
    }

    override fun menuChanged() = Tray.change(app.menu())

    override fun end() {
        ending = true
        closeWindow()
    }

    /** The main thread's work, and its windows' while one is open, until the program ends. */
    fun run(endsWithWindow: Boolean) {
        DesktopNativeMainThread.wake = wakesWindows ?: ring
        while (true) {
            // Returns once no window is open.
            runWindows()
            DesktopNativeMainThread.wake = ring
            DesktopNativeMainThread.runs()
            if (ending || endsWithWindow) return
            if (window?.isOpen == true || DesktopNativeMainThread.hasWork) continue
            memScoped { read(bell[0], allocArray<ByteVar>(BELL), BELL.toULong()) }
        }
    }

    /** By the entry in the directory that desktops start programs from (freedesktop.org's Autostart). */
    override fun startAtLogin(on: Boolean) {
        val configuration = getenv("XDG_CONFIG_HOME")?.toKString()?.takeIf { it.startsWith("/") }?.let(FilePath::of) ?: userHome()?.resolve(".config") ?: return
        val entry = startedFile()?.let { program ->
            // Within quotes these four are written with a backslash, itself doubled as in any text of an entry, and a % as two.
            val command = program.text.replace(Regex("""[\\"`$]""")) { """\\""" + if (it.value == "\\") """\\""" else it.value }.replace("%", "%%")
            "[Desktop Entry]\nType=Application\nName=emoshi\nExec=\"$command\"\nTerminal=false\n"
        } ?: return
        writeFile(configuration.resolve("autostart/emoshi.desktop"), entry.takeIf { on })
    }

    private companion object {
        const val BELL = 64
    }
}

/** The file that people start: the one that unpacked this program, where one did. */
private fun startedFile(): FilePath? = getenv(SINGLE_FILE)?.toKString()?.takeIf { it.isNotBlank() }?.let(FilePath::of) ?: programFile()

/**
 * The updater takes the file that unpacked this program for the program's own only where both have one name
 * (toolkit.updates.programOf), and people keep that file under any. So where the names differ, this program goes on under
 * the other name, as the same process.
 */
internal actual fun runUnderOwnName(args: Array<String>) {
    val file = programFile() ?: return
    val started = startedFile() ?: return
    val unpacked = file.parent ?: return
    // One started from another program's inherits what that was told.
    if (started.name == file.name || !unpacked.text.contains("/.emoshi/apps/") && !unpacked.text.contains("/apps/emoshi-")) return
    val other = unpacked.resolve(started.name)
    link(file.text, other.text)
    memScoped {
        val words = allocArray<CPointerVar<ByteVar>>(args.size + 2)
        words[0] = other.text.cstr.ptr
        args.forEachIndexed { at, word -> words[at + 1] = word.cstr.ptr }
        words[args.size + 1] = null
        execv(other.text, words)
    }
}

private const val SINGLE_FILE = "TOOLKIT_SINGLE_FILE"
