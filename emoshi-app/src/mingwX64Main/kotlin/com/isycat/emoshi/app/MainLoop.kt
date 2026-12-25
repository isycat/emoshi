@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.ui.util.DesktopNativeMainThread
import androidx.compose.ui.window.atNextRefresh
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.Runnable
import platform.windows.*

/** Runs [work] on the main thread, which owns emoshi's windows. */
internal fun onMain(work: () -> Unit) = DesktopNativeMainThread.dispatcher.dispatch(EmptyCoroutineContext, Runnable(work))

/** The main thread's loop: Windows' messages, the work queued for the thread, and the windows' frames. */
internal object MainLoop {
    val windows = HashMap<Long, SceneWindow>()

    /** Runs as the person changes how Windows looks, once for each window. */
    var onTheme: () -> Unit = {}

    /** The character the key press being handled types, 0 where none. */
    var typed = 0
        private set
    private var firstHalf = 0
    private val woken = CreateEventW(null, 0, 0, null)
    private var ending = false
    private var waitingForFrame = false

    /** Before the first window. */
    fun prepare() {
        // Compose readies its Windows side as it is first asked for anything: the monitors' own scales, the clipboard.
        atNextRefresh {}
        // Its wait for work is not used.
        DesktopNativeMainThread.wake = { SetEvent(woken) }
        SceneWindow.register()
    }

    /** A window's content changed: it is drawn at the screen's next refresh. */
    fun frameWanted() {
        if (waitingForFrame) return
        waitingForFrame = true
        atNextRefresh {
            waitingForFrame = false
            for (window in windows.values.toList()) window.drawIfStale()
        }
    }

    fun end() {
        ending = true
    }

    fun run() = memScoped {
        val events = allocArrayOf(woken)
        while (!ending) {
            DesktopNativeMainThread.runs()
            handleMessages()
            if (!ending && !DesktopNativeMainThread.hasWork) {
                MsgWaitForMultipleObjectsEx(1u, events, INFINITE, QS_ALLINPUT.toUInt(), MWMO_INPUTAVAILABLE.toUInt())
            }
        }
    }

    private fun handleMessages() = memScoped {
        val message = alloc<MSG>()
        val character = alloc<MSG>()
        while (PeekMessageW(message.ptr, null, 0u, 0u, PM_REMOVE.toUInt()) != 0) {
            val kind = message.message.toInt()
            typed = 0
            if (kind == WM_KEYDOWN || kind == WM_SYSKEYDOWN) {
                // What the key types is queued right behind its press, which carries it to Compose.
                TranslateMessage(message.ptr)
                while (PeekMessageW(character.ptr, message.hwnd, WM_CHAR.toUInt(), WM_CHAR.toUInt(), PM_REMOVE.toUInt()) != 0) {
                    typed = whole(character.wParam.toInt())
                }
            }
            DispatchMessageW(message.ptr)
        }
    }

    /** The character [unit] ends: an emoji comes in two halves, each with a key press of its own. */
    private fun whole(unit: Int): Int = when (unit) {
        in 0xD800..0xDBFF -> 0.also { firstHalf = unit }
        in 0xDC00..0xDFFF -> 0x10000 + ((firstHalf - 0xD800) shl 10) + (unit - 0xDC00)
        else -> unit
    }
}
