@file:OptIn(ExperimentalForeignApi::class, InternalComposeUiApi::class)

package com.isycat.emoshi.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.DesktopNativeWheel
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.unit.IntSize
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.toLong
import kotlinx.cinterop.value
import kotlinx.cinterop.wcstr
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface
import platform.windows.*

/**
 * A window of Windows' that shows a [Scene]. Where its picture is not opaque, the compositor shows what is behind. The
 * main thread owns it.
 */
internal open class SceneWindow(style: UInt, extended: UInt, title: String, content: @Composable () -> Unit) {
    val handle: HWND = CreateWindowExW(extended, CLASS_NAME, title, style, 0, 0, 0, 0, null, null, GetModuleHandleW(null), null)!!
    protected val scene = Scene(onStale = { MainLoop.frameWanted() }, onPointerIcon = ::showCursor, content)
    private var frame: Frame? = null
    private var cursor: HCURSOR? = LoadCursorW(null, IDC_ARROW)
    private var pointerInside = false
    private var pointerAt = Offset.Zero

    /** Whether it is to be drawn as its content changes. */
    var drawn = false

    init {
        MainLoop.windows[handle.toLong()] = this
    }

    /** Draws the content [size] large and puts it on the window. */
    fun draw(size: IntSize) {
        if (size.width <= 0 || size.height <= 0) return
        val frame = frame?.takeIf { it.size == size } ?: Frame(size).also {
            frame?.close()
            frame = it
        }
        scene.draw(frame.canvas, size, scaleOf(handle))
        frame.show(handle)
    }

    /** Draws the content anew where it changed. */
    fun drawIfStale() {
        if (drawn && scene.stale) draw(inside())
    }

    /** Lets go of the picture, which takes as much memory as its size does. */
    fun forgetPicture() {
        frame?.close()
        frame = null
    }

    protected fun inside(): IntSize = memScoped {
        val area = alloc<RECT>()
        GetClientRect(handle, area.ptr)
        IntSize(area.right, area.bottom)
    }

    open fun close() {
        drawn = false
        MainLoop.windows -= handle.toLong()
        DestroyWindow(handle)
        scene.close()
        forgetPicture()
    }

    private fun showCursor(icon: PointerIcon) {
        cursor = LoadCursorW(null, if (icon == PointerIcon.Text) IDC_IBEAM else if (icon == PointerIcon.Hand) IDC_HAND else IDC_ARROW)
        SetCursor(cursor)
    }

    /** Answers [message]; null where Windows' own handling stands. */
    open fun handle(message: Int, wParam: WPARAM, lParam: LPARAM): LRESULT? {
        when (message) {
            WM_ERASEBKGND -> return 1
            WM_PAINT -> {
                ValidateRect(handle, null)
                frame?.show(handle)
            }
            WM_SETTINGCHANGE, ACCENT_CHANGED -> {
                MainLoop.onTheme()
                return null
            }
            WM_SETCURSOR -> if (low(lParam) == HTCLIENT) SetCursor(cursor) else return null
            WM_SETFOCUS, WM_KILLFOCUS -> scene.focused(message == WM_SETFOCUS)
            WM_MOUSEMOVE -> {
                pointerAt = Offset(signedLow(lParam), signedHigh(lParam))
                if (!pointerInside) {
                    pointerInside = true
                    memScoped {
                        val track = alloc<TRACKMOUSEEVENT>()
                        track.cbSize = sizeOf<TRACKMOUSEEVENT>().toUInt()
                        track.dwFlags = TME_LEAVE.toUInt()
                        track.hwndTrack = handle
                        TrackMouseEvent(track.ptr)
                    }
                    scene.pointer(PointerEventType.Enter, pointerAt, modifiers(), buttons(wParam))
                }
                scene.pointer(PointerEventType.Move, pointerAt, modifiers(), buttons(wParam))
            }
            WM_MOUSELEAVE -> {
                pointerInside = false
                scene.pointer(PointerEventType.Exit, pointerAt, modifiers(), PointerButtons())
            }
            WM_LBUTTONDOWN, WM_LBUTTONUP -> button(message == WM_LBUTTONDOWN, PointerButton.Primary, wParam, lParam)
            WM_RBUTTONDOWN, WM_RBUTTONUP -> button(message == WM_RBUTTONDOWN, PointerButton.Secondary, wParam, lParam)
            WM_MOUSEWHEEL -> wheel(wParam, lParam)
            WM_KEYDOWN, WM_KEYUP -> key(wParam.toInt(), message == WM_KEYDOWN)
            WM_SYSKEYDOWN, WM_SYSKEYUP -> {
                key(wParam.toInt(), message == WM_SYSKEYDOWN)
                return null
            }
            else -> return null
        }
        return 0
    }

    private fun button(pressed: Boolean, button: PointerButton, wParam: WPARAM, lParam: LPARAM) {
        // While one is held the window keeps the pointer, so its release comes here wherever it is.
        if (pressed) SetCapture(handle) else if (low(wParam.toLong()) and (MK_LBUTTON or MK_RBUTTON) == 0) ReleaseCapture()
        pointerAt = Offset(signedLow(lParam), signedHigh(lParam))
        scene.pointer(if (pressed) PointerEventType.Press else PointerEventType.Release, pointerAt, modifiers(), buttons(wParam), button)
    }

    private fun wheel(wParam: WPARAM, lParam: LPARAM) = memScoped {
        // A wheel's place is the screen's.
        val at = alloc<POINT>()
        at.x = signedLow(lParam).toInt()
        at.y = signedHigh(lParam).toInt()
        ScreenToClient(handle, at.ptr)
        val lines = alloc<UIntVar>()
        lines.value = 3u
        SystemParametersInfoW(SPI_GETWHEELSCROLLLINES.toUInt(), 0u, lines.ptr, 0u)
        val byPage = lines.value == UInt.MAX_VALUE
        scene.pointer(
            PointerEventType.Scroll, Offset(at.x.toFloat(), at.y.toFloat()), modifiers(), buttons(wParam),
            scroll = Offset(0f, -signedHigh(wParam.toLong()) / WHEEL_DELTA),
            nativeEvent = DesktopNativeWheel(if (byPage) 1 else lines.value.toInt(), byPage, precise = true),
        )
    }

    private fun key(code: Int, pressed: Boolean) {
        scene.key(
            KeyEvent(
                key = KEYS[code] ?: Key.Unknown,
                type = if (pressed) KeyEventType.KeyDown else KeyEventType.KeyUp,
                codePoint = if (pressed) MainLoop.typed else 0,
                isCtrlPressed = down(VK_CONTROL), isMetaPressed = down(VK_LWIN) || down(VK_RWIN), isAltPressed = down(VK_MENU),
                isShiftPressed = down(VK_SHIFT),
                // Without one, Compose takes the modifiers it saw last for those held now.
                nativeEvent = this,
            ),
        )
    }

    private fun buttons(wParam: WPARAM) = low(wParam.toLong()).let {
        PointerButtons(isPrimaryPressed = it and MK_LBUTTON != 0, isSecondaryPressed = it and MK_RBUTTON != 0, isTertiaryPressed = it and MK_MBUTTON != 0)
    }

    private fun modifiers() = PointerKeyboardModifiers(
        isCtrlPressed = GetAsyncKeyState(VK_CONTROL) < 0, isMetaPressed = GetAsyncKeyState(VK_LWIN) < 0 || GetAsyncKeyState(VK_RWIN) < 0,
        isAltPressed = GetAsyncKeyState(VK_MENU) < 0, isShiftPressed = GetAsyncKeyState(VK_SHIFT) < 0,
    )

    private fun down(key: Int) = GetKeyState(key) < 0

    companion object {
        private const val CLASS_NAME = "emoshi.window"

        /** WM_DWMCOLORIZATIONCOLORCHANGED */
        private const val ACCENT_CHANGED = 0x0320

        /** The keys that emoshi's own text fields know. */
        private val KEYS = mapOf(
            VK_RETURN to Key.Enter, VK_ESCAPE to Key.Escape, VK_TAB to Key.Tab, VK_BACK to Key.Backspace, VK_DELETE to Key.Delete,
            VK_INSERT to Key.Insert, VK_LEFT to Key.DirectionLeft, VK_RIGHT to Key.DirectionRight, VK_UP to Key.DirectionUp,
            VK_DOWN to Key.DirectionDown, VK_HOME to Key.MoveHome, VK_END to Key.MoveEnd, VK_PRIOR to Key.PageUp, VK_NEXT to Key.PageDown,
            VK_SPACE to Key.Spacebar, 'A'.code to Key.A, 'C'.code to Key.C, 'V'.code to Key.V, 'X'.code to Key.X, 'Y'.code to Key.Y,
            'Z'.code to Key.Z,
        )

        /** Tells Windows of the kind of window. Once, before the first. */
        fun register() = memScoped {
            val windowClass = alloc<WNDCLASSEXW>()
            windowClass.cbSize = sizeOf<WNDCLASSEXW>().toUInt()
            windowClass.lpfnWndProc = staticCFunction(::sceneWindow)
            windowClass.hInstance = GetModuleHandleW(null)
            windowClass.lpszClassName = CLASS_NAME.wcstr.ptr
            RegisterClassExW(windowClass.ptr)
        }

        fun low(value: Long) = (value and 0xFFFF).toInt()

        // Signed: left of or above the main monitor, or outside the window, places are negative.
        fun signedLow(value: Long) = value.toShort().toFloat()
        fun signedHigh(value: Long) = (value shr 16).toShort().toFloat()
    }
}

/** A picture [size] large that Skia draws and GDI puts on a window, both in the same memory. */
private class Frame(val size: IntSize) {
    private val context = CreateCompatibleDC(null)
    private val bitmap: HBITMAP?
    private val old: HGDIOBJ?
    private val surface: Surface

    init {
        memScoped {
            val info = alloc<BITMAPINFO>()
            info.bmiHeader.biSize = sizeOf<BITMAPINFOHEADER>().toUInt()
            info.bmiHeader.biWidth = size.width
            // Its first row at the top.
            info.bmiHeader.biHeight = -size.height
            info.bmiHeader.biPlanes = 1u
            info.bmiHeader.biBitCount = 32u
            info.bmiHeader.biCompression = BI_RGB.toUInt()
            val pixels = alloc<COpaquePointerVar>()
            bitmap = CreateDIBSection(context, info.ptr, DIB_RGB_COLORS.toUInt(), pixels.ptr, null, 0u)
            old = SelectObject(context, bitmap)
            surface = Surface.makeRasterDirect(ImageInfo.makeN32Premul(size.width, size.height), pixels.value!!.rawValue, size.width * 4)
        }
    }

    val canvas: Canvas get() = surface.canvas

    /** Copied whole, its alpha too. */
    fun show(window: HWND) {
        val screen = GetDC(window)
        GdiFlush()
        BitBlt(screen, 0, 0, size.width, size.height, context, 0, 0, SRCCOPY.toUInt())
        ReleaseDC(window, screen)
    }

    fun close() {
        surface.close()
        SelectObject(context, old)
        DeleteObject(bitmap)
        DeleteDC(context)
    }
}

/** [window]'s device pixels per dp (GetDpiForWindow, Windows 10 and later). */
internal fun scaleOf(window: HWND): Float {
    val dpi = GetProcAddress(GetModuleHandleW("user32.dll"), "GetDpiForWindow")
        ?.reinterpret<CFunction<(HWND?) -> UInt>>()?.invoke(window) ?: 96u
    return dpi.toFloat() / 96f
}

private fun sceneWindow(window: HWND?, message: UINT, wParam: WPARAM, lParam: LPARAM): LRESULT =
    MainLoop.windows[window.toLong()]?.handle(message.toInt(), wParam, lParam) ?: DefWindowProcW(window, message, wParam, lParam)
