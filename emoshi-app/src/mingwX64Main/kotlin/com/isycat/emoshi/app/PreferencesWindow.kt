@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.ui.window.NativeWindow
import androidx.compose.ui.window.Window
import kotlin.math.roundToInt
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.toLong
import kotlinx.cinterop.value
import platform.windows.*

/**
 * The preferences' window: Windows' own frame without its caption, in whose place the preferences draw theirs. The main
 * thread owns it.
 */
internal object PreferencesWindow : WindowButtons {
    private var window: NativeWindow? = null
    private var procedure: WNDPROC? = null
    private var maximisesAfterPress = false
    private var waiting: (() -> Unit)? = null

    private val handle: HWND? get() = window?.takeIf { it.isOpen }?.id?.toLong()?.toCPointer()

    /** Opens the window, or brings it to the front. */
    fun open(preferences: Preferences) {
        if (handle == null) {
            Window("emoshi", PREFERENCES_SIZE, icon = Mark) {
                this@PreferencesWindow.window = this.window
                PreferencesScreen(preferences, this@PreferencesWindow)
            }
            handle?.let(::withoutCaption)
        }
        val shown = handle ?: return
        if (IsIconic(shown) != 0) ShowWindow(shown, SW_RESTORE)
        SetForegroundWindow(shown)
    }

    /** Whether the person types into it. */
    val inFront: Boolean get() = handle.let { it != null && it == GetForegroundWindow() }

    /** Runs [work] once the window has had every key pressed so far. */
    fun afterKeys(work: () -> Unit) {
        waiting = work
        pressNothing()
    }

    // Each runs from the event loop: in the press that asks for it, the system would still wait for that press's end.

    override fun move() = post(MOVE)
    override fun minimise() = post(MINIMISE)
    override fun maximise() = post(MAXIMISE)

    override fun close() = onMain {
        window?.close()
        window = null
    }

    private fun post(message: Int) {
        PostMessageW(handle, message.toUInt(), 0u, 0)
    }

    private fun withoutCaption(window: HWND) {
        procedure = SetWindowLongPtrW(window, GWLP_WNDPROC, staticCFunction(::preferencesWindow).toLong()).toCPointer()
        memScoped {
            val dark = alloc<IntVar>()
            dark.value = 1
            DwmSetWindowAttribute(window, DWMWA_USE_IMMERSIVE_DARK_MODE, dark.ptr, sizeOf<IntVar>().toUInt())
        }
        // Compose sized what is inside the frame; the caption's height goes with it.
        val scale = scaleOf(window)
        val width = (PREFERENCES_SIZE.width.value * scale).roundToInt()
        val height = (PREFERENCES_SIZE.height.value * scale).roundToInt()
        memScoped {
            val whole = alloc<RECT>()
            val inside = alloc<RECT>()
            GetWindowRect(window, whole.ptr)
            GetClientRect(window, inside.ptr)
            val sides = whole.right - whole.left - inside.right
            SetWindowPos(
                window, null, 0, 0, width + sides, height + sides / 2,
                (SWP_FRAMECHANGED or SWP_NOMOVE or SWP_NOZORDER or SWP_NOACTIVATE).toUInt(),
            )
        }
    }

    fun handle(window: HWND?, message: UINT, wParam: WPARAM, lParam: LPARAM): LRESULT {
        fun usual() = CallWindowProcW(procedure, window, message, wParam, lParam)
        when (message.toInt()) {
            WM_NCCALCSIZE -> if (wParam != 0uL) {
                val inside = lParam.toCPointer<RECT>()!!.pointed
                val left = inside.left
                val top = inside.top
                val result = usual()
                // Maximised, the frame stands past the screen's edges, on top as on the sides.
                inside.top = top + if (IsZoomed(window) != 0) inside.left - left else 0
                return result
            }
            WM_NCHITTEST -> {
                val result = usual()
                return if (result == HTCLIENT.toLong() && onTopEdge(window!!, lParam)) HTTOP.toLong() else result
            }
            WM_GETMINMAXINFO -> {
                val scale = scaleOf(window!!)
                val sizes = lParam.toCPointer<MINMAXINFO>()!!.pointed
                val result = usual()
                sizes.ptMinTrackSize.x = (NARROWEST * scale).roundToInt()
                sizes.ptMinTrackSize.y = (LOWEST * scale).roundToInt()
                return result
            }
            WM_KEYDOWN -> if (wParam.toInt() == MEANINGLESS) {
                waiting?.invoke()
                waiting = null
                return 0
            }
            MOVE -> {
                if (GetAsyncKeyState(VK_LBUTTON).toInt() and 0x8000 == 0) return 0
                val at = pointer()
                ReleaseCapture()
                DefWindowProcW(window, WM_NCLBUTTONDOWN.toUInt(), HTCAPTION.toULong(), at)
                // The system's move took the button's release: Compose is told of it, or its next press would be none.
                memScoped {
                    val point = alloc<POINT>()
                    GetCursorPos(point.ptr)
                    ScreenToClient(window, point.ptr)
                    PostMessageW(window, WM_LBUTTONUP.toUInt(), 0u, packed(point.x, point.y))
                }
                return 0
            }
            WM_CAPTURECHANGED -> if (maximisesAfterPress) {
                maximisesAfterPress = false
                maximise()
            }
            MINIMISE -> return DefWindowProcW(window, WM_SYSCOMMAND.toUInt(), SC_MINIMIZE.toULong(), 0)
            MAXIMISE -> {
                // Until the button is released the system would not.
                maximisesAfterPress = GetCapture() == window
                if (maximisesAfterPress) return 0
                val command = if (IsZoomed(window) != 0) SC_RESTORE else SC_MAXIMIZE
                return DefWindowProcW(window, WM_SYSCOMMAND.toUInt(), command.toULong(), 0)
            }
        }
        return usual()
    }

    /** Whether the screen's point in [lParam] is where the window's top edge is dragged. */
    private fun onTopEdge(window: HWND, lParam: LPARAM): Boolean = memScoped {
        val whole = alloc<RECT>()
        GetWindowRect(window, whole.ptr)
        // Signed: left of or above the main monitor the coordinates are negative.
        IsZoomed(window) == 0 && (lParam shr 16).toShort() - whole.top < EDGE * scaleOf(window)
    }

    private fun pointer(): LPARAM = memScoped {
        val at = alloc<POINT>()
        GetCursorPos(at.ptr)
        packed(at.x, at.y)
    }

    private fun packed(x: Int, y: Int): LPARAM = ((y.toLong() and 0xFFFF) shl 16) or (x.toLong() and 0xFFFF)

    private const val MOVE = WM_APP + 0x31
    private const val MINIMISE = WM_APP + 0x32
    private const val MAXIMISE = WM_APP + 0x33
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20u
    private const val EDGE = 4
    private const val NARROWEST = 560
    private const val LOWEST = 360
}

private fun preferencesWindow(window: HWND?, message: UINT, wParam: WPARAM, lParam: LPARAM): LRESULT =
    PreferencesWindow.handle(window, message, wParam, lParam)
