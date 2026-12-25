@file:OptIn(ExperimentalForeignApi::class, ObsoleteWorkersApi::class)

package com.isycat.emoshi.app

import com.isycat.emoshi.Program
import com.isycat.emoshi.Where
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.Worker
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.toKStringFromUtf16
import kotlinx.cinterop.toLong
import kotlinx.cinterop.value
import kotlinx.cinterop.wcstr
import platform.windows.*
import windowsextra.address_bar
import windowsextra.file_description

/**
 * Where the person types: the [window] in front, its [program] and the [site] it shows, where it is a browser, or
 * else its [page]'s title.
 */
internal class Place(val window: HWND?, val program: Program, val site: String?, val page: String?)

/**
 * Finds out where the person types, on a thread of its own: reading a program's name takes a file, and a browser answers
 * for its address when it gets to it. Neither may hold up a key.
 */
internal object Places {
    private val worker = Worker.start(name = "emoshi places")
    private val programs = HashMap<String, Program>()

    fun start() = worker.executeAfter { CoInitializeEx(null, COINIT_MULTITHREADED) }

    /** Tells [KeyThread] what [window] shows, for the lists in [where]. */
    fun ask(window: HWND?, where: Where) = worker.executeAfter {
        val program = programOf(window, programs)
        val file = program.file.lowercase()
        val site = if (file in Where.BROWSERS && where.asksForSite()) siteIn(window, file, where) else null
        val page = if (file in Where.BROWSERS && site == null) Where.pageTitled(titleOf(window)) else null
        KeyThread.answer(Place(window, program, site, page))
    }

    /**
     * Tells [answer], on the main thread, what to call [place] in the lists: in a browser the site it shows, or its page
     * where that has no address, never the browser; null where neither is known.
     */
    fun nameOf(place: Place, answer: (String?) -> Unit) = worker.executeAfter {
        val name = if (place.program.file.lowercase() in Where.BROWSERS) {
            place.site ?: siteAddressed(place.window) ?: titleOf(place.window).let { Where.siteTitled(it) ?: Where.pageTitled(it)?.let(Where::entryOf) }
        } else {
            place.program.name
        }
        onMain { answer(name) }
    }

    private fun siteIn(window: HWND?, file: String, where: Where): String? {
        // Firefox slows itself down for whoever reads its window, so it is read only for sites the person listed.
        if (file !in Where.FIREFOXES || where.namesSites) {
            siteAddressed(window)?.let { return it }
        }
        return Where.siteTitled(titleOf(window))
    }

    /** The site in the browser [window]'s address bar. */
    private fun siteAddressed(window: HWND?): String? = memScoped {
        val text = allocArray<UShortVar>(LONGEST_TEXT)
        if (address_bar(window, text, LONGEST_TEXT) == 0) null else Where.hostOf(text.toKStringFromUtf16())
    }

    /** The names of the programs with a window open, in order. */
    fun open(): List<String> {
        val windows = ArrayList<HWND>()
        val kept = StableRef.create(windows)
        EnumWindows(staticCFunction(::eachWindow), kept.asCPointer().toLong())
        kept.dispose()
        val known = HashMap<String, Program>()
        return windows.map { programOf(it, known).name }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }
    }

    private const val LONGEST_TEXT = 2_048
}

private fun eachWindow(window: HWND?, list: LPARAM): WINBOOL {
    val windows = list.toCPointer<ByteVar>()!!.asStableRef<ArrayList<HWND>>().get()
    if (window != null && isProgramWindow(window)) windows += window
    return 1
}

/** Whether the person sees [window] as a program's: on the screen, with a title, and not a part of another or emoshi's. */
private fun isProgramWindow(window: HWND): Boolean = memScoped {
    if (IsWindowVisible(window) == 0 || GetWindow(window, GW_OWNER.toUInt()) != null || GetWindowTextLengthW(window) == 0) return@memScoped false
    if (GetWindowLongPtrW(window, GWL_EXSTYLE).toInt() and WS_EX_TOOLWINDOW.toInt() != 0) return@memScoped false
    val process = alloc<UIntVar>()
    GetWindowThreadProcessId(window, process.ptr)
    val cloaked = alloc<UIntVar>()
    DwmGetWindowAttribute(window, DWMWA_CLOAKED, cloaked.ptr, sizeOf<UIntVar>().toUInt())
    process.value != GetCurrentProcessId() && cloaked.value == 0u
}

/**
 * Whether [window] takes its whole screen, the taskbar's place too, as a game, a film or a browser after F11 does. One that
 * is only maximized does not, though the taskbar may be hidden: it keeps its title bar.
 */
internal fun isFullScreen(window: HWND?): Boolean = memScoped {
    val monitor = alloc<MONITORINFO>()
    monitor.cbSize = sizeOf<MONITORINFO>().toUInt()
    val area = alloc<RECT>()
    if (GetWindowRect(window, area.ptr) == 0) return@memScoped false
    if (GetMonitorInfoW(MonitorFromWindow(window, MONITOR_DEFAULTTONEAREST.toUInt()), monitor.ptr) == 0) return@memScoped false
    val screen = monitor.rcMonitor
    val covers = area.left <= screen.left && area.top <= screen.top && area.right >= screen.right && area.bottom >= screen.bottom
    covers && !(IsZoomed(window) != 0 && GetWindowLongPtrW(window, GWL_STYLE).toInt() and WS_CAPTION == WS_CAPTION)
}

private fun titleOf(window: HWND?): String = memScoped {
    val text = allocArray<UShortVar>(LONGEST_TITLE)
    if (GetWindowTextW(window, text, LONGEST_TITLE) == 0) "" else text.toKStringFromUtf16()
}

/** [window]'s program, its name read once for each file and kept in [known]. */
private fun programOf(window: HWND?, known: MutableMap<String, Program>): Program = memScoped {
    var path = pathOf(window)
    // Windows' own frame round a Store app, which is another program's window inside it.
    if (path.endsWith("\\ApplicationFrameHost.exe", ignoreCase = true)) {
        FindWindowExW(window, null, "Windows.UI.Core.CoreWindow", null)?.let { path = pathOf(it) }
    }
    known.getOrPut(path) {
        val file = path.substringAfterLast('\\')
        val described = allocArray<UShortVar>(LONGEST_TITLE)
        val name = if (path.isNotEmpty() && file_description(path.wcstr, described, LONGEST_TITLE) != 0) described.toKStringFromUtf16().trim() else ""
        Program(name.ifEmpty { file.substringBeforeLast('.') }, file)
    }
}

private fun pathOf(window: HWND?): String = memScoped {
    val id = alloc<UIntVar>()
    GetWindowThreadProcessId(window, id.ptr)
    val process = OpenProcess(QUERY_LIMITED, 0, id.value) ?: return@memScoped ""
    val path = allocArray<UShortVar>(LONGEST_PATH)
    val length = alloc<UIntVar>()
    length.value = LONGEST_PATH.toUInt()
    val named = QueryFullProcessImageNameW(process, 0u, path, length.ptr)
    CloseHandle(process)
    if (named == 0) "" else path.toKStringFromUtf16()
}

private const val LONGEST_TITLE = 512
private const val LONGEST_PATH = 1_024
private const val QUERY_LIMITED = 0x1000u
private const val DWMWA_CLOAKED = 14u
