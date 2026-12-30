@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.toLong
import kotlinx.cinterop.value
import platform.windows.*

/** The preferences, or the first run's questions, in a window while they are open. The main thread owns it. */
internal object PreferencesWindow {
    private var window: FramelessWindow? = null

    /** Opens the window, or brings it to the front. */
    fun open(preferences: Preferences) {
        val shown = window ?: FramelessWindow.of(preferences).also { window = it }
        if (IsIconic(shown.handle) != 0) ShowWindow(shown.handle, SW_RESTORE)
        mayComeToFront()
        SetForegroundWindow(shown.handle)
    }

    fun close() {
        window?.close()
        window = null
    }
}

/** A window with Windows' own frame but without its caption, in whose place the preferences draw theirs. */
private class FramelessWindow private constructor(size: DpSize, private val buttons: PostedButtons, content: @Composable () -> Unit) :
    SceneWindow(WS_OVERLAPPEDWINDOW.toUInt(), 0u, "emoshi", content) {

    private var maximisesAfterPress = false
    private val icons = listOf(ICON_BIG to SM_CXICON, ICON_SMALL to SM_CXSMICON).map { (kind, size) -> kind to markIcon(GetSystemMetrics(size)) }

    init {
        buttons.window = handle
        for ((kind, icon) in icons) SendMessageW(handle, WM_SETICON.toUInt(), kind.toULong(), icon.toLong())
        memScoped {
            val dark = alloc<IntVar>()
            dark.value = 1
            DwmSetWindowAttribute(handle, DWMWA_USE_IMMERSIVE_DARK_MODE, dark.ptr, sizeOf<IntVar>().toUInt())
            // In the middle of the monitor the person is at.
            val at = alloc<POINT>()
            GetCursorPos(at.ptr)
            val area = workArea(at.x, at.y)
            SetWindowPos(handle, null, area.left, area.top, 0, 0, (SWP_NOSIZE or SWP_NOZORDER or SWP_NOACTIVATE).toUInt())
            val scale = scaleOf(handle)
            val whole = alloc<RECT>()
            val inside = alloc<RECT>()
            SetWindowPos(handle, null, 0, 0, 800, 600, (SWP_NOMOVE or SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED).toUInt())
            GetWindowRect(handle, whole.ptr)
            GetClientRect(handle, inside.ptr)
            val width = (size.width.value * scale).roundToInt() + whole.right - whole.left - inside.right
            val height = ((size.height.value * scale).roundToInt() + whole.bottom - whole.top - inside.bottom).coerceAtMost(area.height)
            drawn = true
            SetWindowPos(
                handle, null, area.left + (area.width - width) / 2, area.top + (area.height - height) / 2, width, height,
                SWP_NOZORDER.toUInt(),
            )
        }
        ShowWindow(handle, SW_SHOWNORMAL)
    }

    override fun close() {
        super.close()
        for ((_, icon) in icons) DestroyIcon(icon)
    }

    override fun handle(message: Int, wParam: WPARAM, lParam: LPARAM): LRESULT? {
        fun usual() = DefWindowProcW(handle, message.toUInt(), wParam, lParam)
        when (message) {
            WM_NCCALCSIZE -> if (wParam != 0uL) {
                val inside = lParam.toCPointer<RECT>()!!.pointed
                val left = inside.left
                val top = inside.top
                val result = usual()
                // Maximised, the frame stands past the screen's edges, on top as on the sides.
                inside.top = top + if (IsZoomed(handle) != 0) inside.left - left else 0
                return result
            }
            WM_NCHITTEST -> {
                val result = usual()
                return if (result == HTCLIENT.toLong() && onTopEdge(lParam)) HTTOP.toLong() else result
            }
            WM_GETMINMAXINFO -> {
                val scale = scaleOf(handle)
                val sizes = lParam.toCPointer<MINMAXINFO>()!!.pointed
                val result = usual()
                sizes.ptMinTrackSize.x = (NARROWEST * scale).roundToInt()
                sizes.ptMinTrackSize.y = (LOWEST * scale).roundToInt()
                return result
            }
            // Drawn at once: the system waits for the picture while the person drags an edge.
            WM_SIZE -> if (wParam.toInt() != SIZE_MINIMIZED && drawn) draw(IntSize(low(lParam), low(lParam shr 16)))
            WM_DPICHANGED -> {
                val told = lParam.toCPointer<RECT>()!!.pointed
                SetWindowPos(
                    handle, null, told.left, told.top, told.right - told.left, told.bottom - told.top, (SWP_NOZORDER or SWP_NOACTIVATE).toUInt(),
                )
                return 0
            }
            WM_CLOSE -> {
                onMain(PreferencesWindow::close)
                return 0
            }
            MOVE -> {
                if (GetAsyncKeyState(VK_LBUTTON).toInt() and 0x8000 == 0) return 0
                val at = pointer()
                ReleaseCapture()
                DefWindowProcW(handle, WM_NCLBUTTONDOWN.toUInt(), HTCAPTION.toULong(), at)
                // The system's move took the button's release: Compose is told of it, or its next press would be none.
                memScoped {
                    val point = alloc<POINT>()
                    GetCursorPos(point.ptr)
                    ScreenToClient(handle, point.ptr)
                    PostMessageW(handle, WM_LBUTTONUP.toUInt(), 0u, packed(point.x, point.y))
                }
                return 0
            }
            WM_CAPTURECHANGED -> if (maximisesAfterPress) {
                maximisesAfterPress = false
                buttons.maximise()
            }
            MINIMISE -> return DefWindowProcW(handle, WM_SYSCOMMAND.toUInt(), SC_MINIMIZE.toULong(), 0)
            MAXIMISE -> {
                // Until the button is released the system would not.
                maximisesAfterPress = GetCapture() == handle
                if (maximisesAfterPress) return 0
                val command = if (IsZoomed(handle) != 0) SC_RESTORE else SC_MAXIMIZE
                return DefWindowProcW(handle, WM_SYSCOMMAND.toUInt(), command.toULong(), 0)
            }
        }
        return super.handle(message, wParam, lParam)
    }

    /** Whether the screen's point in [lParam] is where the window's top edge is dragged. */
    private fun onTopEdge(lParam: LPARAM): Boolean = memScoped {
        val whole = alloc<RECT>()
        GetWindowRect(handle, whole.ptr)
        // Signed: left of or above the main monitor the coordinates are negative.
        IsZoomed(handle) == 0 && (lParam shr 16).toShort() - whole.top < EDGE * scaleOf(handle)
    }

    private fun pointer(): LPARAM = memScoped {
        val at = alloc<POINT>()
        GetCursorPos(at.ptr)
        packed(at.x, at.y)
    }

    private fun packed(x: Int, y: Int): LPARAM = ((y.toLong() and 0xFFFF) shl 16) or (x.toLong() and 0xFFFF)

    companion object {
        /** For [preferences] as they are set up or not. */
        fun of(preferences: Preferences): FramelessWindow {
            val buttons = PostedButtons()
            return if (preferences.settings.isSetUp) {
                FramelessWindow(PREFERENCES_SIZE, buttons) { PreferencesScreen(preferences, buttons) }
            } else {
                FramelessWindow(SETUP_SIZE, buttons) { SetupScreen(preferences, buttons, onClose = buttons::close) }
            }
        }

        private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20u
        private const val EDGE = 4
        private const val NARROWEST = 560
        private const val LOWEST = 360
        private const val WM_DPICHANGED = 0x02E0
    }
}

/** Each runs from the loop: in the press that asks for it, the system would still wait for that press's end. */
private class PostedButtons : WindowButtons {
    var window: HWND? = null

    override fun move() = post(MOVE)
    override fun minimise() = post(MINIMISE)
    override fun maximise() = post(MAXIMISE)
    override fun close() = post(WM_CLOSE)

    private fun post(message: Int) {
        PostMessageW(window, message.toUInt(), 0u, 0)
    }
}

private const val MOVE = WM_APP + 1
private const val MINIMISE = WM_APP + 2
private const val MAXIMISE = WM_APP + 3
