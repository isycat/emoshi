@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.DesktopNativeMainThread
import androidx.compose.ui.window.NativeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.renderWindows
import com.isycat.emoshi.Look
import com.isycat.emoshi.picker.PickerStyle
import com.isycat.emoshi.picker.shadowRoom
import kotlin.concurrent.Volatile
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.roundToInt
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readValue
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.value
import kotlinx.coroutines.Runnable
import platform.windows.*
import windowsextra.acrylic

/** Runs [work] on the main thread, which owns emoshi's windows. */
internal fun onMain(work: () -> Unit) = DesktopNativeMainThread.dispatcher.dispatch(EmptyCoroutineContext, Runnable(work))

/**
 * A window over every other that never has the keyboard's focus, for the picker and for its menus. It is made once, so
 * showing it is only drawing and placing it; while closed it is cloaked (kept by the compositor, not on the screen). The
 * main thread owns it.
 *
 * In Windows' look on Windows 11 the window is the panel, with the system's corners, border, shadow and acrylic.
 * Otherwise [content] draws them itself, in a window with room round the panel for its shadow.
 */
internal class Overlay(style: PickerStyle, private val content: @Composable (PickerStyle, framed: Boolean) -> Unit) {
    private lateinit var window: NativeWindow
    private var style by mutableStateOf(style)

    /** Whether the system draws the panel's frame. */
    private var native by mutableStateOf(false)

    /** Whether the system draws the panel's surface. */
    private var translucent by mutableStateOf(false)
    private var measured = IntSize.Zero
    private var cloaked = false

    /** Whether it is shown, or about to be. */
    var open = false
        private set

    /** The panel on the screen, empty while closed. */
    @Volatile
    var panel = IntRect.Zero
        private set

    private val handle: HWND get() = window.id.toLong().toCPointer()!!

    init {
        withoutActivation {
            Window("emoshi") {
                this@Overlay.window = this.window
                val surface = when {
                    !native -> Modifier.padding(this@Overlay.style.shadowRoom)
                    translucent -> Modifier
                    else -> Modifier.background(this@Overlay.style.panel)
                }
                Box(surface) {
                    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).onSizeChanged { measured = it }) {
                        content(this@Overlay.style, !native)
                    }
                }
            }
        }
        cloak(true)
        SetWindowLongPtrW(handle, GWL_STYLE, (WS_POPUP or WS_VISIBLE.toUInt()).toLong())
        SetWindowLongPtrW(handle, GWL_EXSTYLE, (WS_EX_NOACTIVATE or WS_EX_TOOLWINDOW or WS_EX_TOPMOST).toLong())
        transparent()
        SetWindowPos(handle, HWND_TOPMOST, OFF_SCREEN, OFF_SCREEN, 1, 1, (SWP_NOACTIVATE or SWP_FRAMECHANGED).toUInt())
    }

    /** Whether [x], [y] on the screen is on the panel itself, not on its shadow. Any thread may ask. */
    fun holds(x: Int, y: Int): Boolean = panel.let { x in it.left until it.right && y in it.top until it.bottom }

    /**
     * Shows the panel in [style], [size] large (null: as large as its content), on the monitor at [near]. [place] tells
     * where its corner goes from the monitor's work area, its scale and the panel's size, all in pixels. [onShown] runs
     * where the panel was closed before.
     */
    fun show(style: PickerStyle, size: DpSize?, near: IntOffset, onShown: () -> Unit = {}, place: (IntRect, Float, IntSize) -> IntOffset) {
        open = true
        if (cloaked) surface(style)
        Snapshot.sendApplyNotifications()
        // Compose has queued its work for the change by now: the window takes its new size and picture in one frame.
        onMain {
            if (!open) return@onMain
            val area = workArea(near)
            // On its monitor first: the monitor's scale, which the size follows, is the window's only once it is there.
            if (cloaked) SetWindowPos(handle, HWND_TOPMOST, area.left, area.top, 0, 0, (SWP_NOACTIVATE or SWP_NOSIZE).toUInt())
            val scale = scale()
            if (size == null) {
                val room = (LARGEST_MENU * scale).roundToInt()
                SetWindowPos(handle, null, 0, 0, room, room, (SWP_NOACTIVATE or SWP_NOMOVE or SWP_NOZORDER).toUInt())
                renderWindows()
            }
            val whole = size?.let { IntSize((it.width.value * scale).roundToInt(), (it.height.value * scale).roundToInt()) } ?: measured
            val at = place(area, scale, whole)
            val shadow = if (native) IntRect.Zero else shadow(scale)
            panel = IntRect(at, whole)
            SetWindowPos(
                handle, HWND_TOPMOST, at.x - shadow.left, at.y - shadow.top,
                whole.width + shadow.left + shadow.right, whole.height + shadow.top + shadow.bottom, SWP_NOACTIVATE.toUInt(),
            )
            renderWindows()
            if (cloaked) {
                DwmFlush()
                cloak(false)
                onShown()
            }
        }
    }

    fun hide() {
        if (!open) return
        open = false
        panel = IntRect.Zero
        cloak(true)
        SetWindowPos(handle, null, OFF_SCREEN, OFF_SCREEN, 0, 0, (SWP_NOACTIVATE or SWP_NOSIZE or SWP_NOZORDER).toUInt())
    }

    fun close() = window.close()

    /** Takes the frame and the surface [style] has. */
    private fun surface(style: PickerStyle) {
        this.style = style
        val windows = style.look == Look.Windows
        // Windows before 11 does not know the attribute.
        native = attribute(CORNERS, if (windows) ROUND else SQUARE) && windows
        val dark = style.panel == PickerStyle.WindowsDark.panel
        if (native) attribute(DARK, if (dark) 1 else 0)
        translucent = native && systemIsTransparent() && acrylic(handle, if (dark) DARK_TINT else LIGHT_TINT) != 0
        if (!translucent) acrylic(handle, 0u)
    }

    private fun workArea(near: IntOffset): IntRect = memScoped {
        val at = alloc<POINT>()
        at.x = near.x
        at.y = near.y
        val monitor = alloc<MONITORINFO>()
        monitor.cbSize = sizeOf<MONITORINFO>().toUInt()
        GetMonitorInfoW(MonitorFromPoint(at.readValue(), MONITOR_DEFAULTTONEAREST.toUInt()), monitor.ptr)
        monitor.rcWork.run { IntRect(left, top, right, bottom) }
    }

    /** The room round the panel for its shadow, in pixels. */
    private fun shadow(scale: Float): IntRect = style.shadowRoom.let {
        IntRect(
            (it.calculateLeftPadding(LayoutDirection.Ltr).value * scale).roundToInt(), (it.calculateTopPadding().value * scale).roundToInt(),
            (it.calculateRightPadding(LayoutDirection.Ltr).value * scale).roundToInt(), (it.calculateBottomPadding().value * scale).roundToInt(),
        )
    }

    private fun scale() = scaleOf(handle)

    private fun cloak(on: Boolean) {
        cloaked = on
        attribute(CLOAK, if (on) 1 else 0)
    }

    /** Whether the compositor took the window's [attribute]. */
    private fun attribute(attribute: UInt, to: Int): Boolean = memScoped {
        val value = alloc<IntVar>()
        value.value = to
        DwmSetWindowAttribute(handle, attribute, value.ptr, sizeOf<IntVar>().toUInt()) == S_OK
    }

    /** What the panel leaves undrawn shows what is behind: the compositor blends the window by its alpha. */
    private fun transparent() = memScoped {
        // An empty region: Windows blurs nothing and still honours the alpha.
        val nowhere = CreateRectRgn(0, 0, -1, -1)
        val blend = alloc<DWM_BLURBEHIND>()
        blend.dwFlags = (DWM_BB_ENABLE or DWM_BB_BLURREGION).toUInt()
        blend.fEnable = 1
        blend.hRgnBlur = nowhere
        DwmEnableBlurBehindWindow(handle, blend.ptr)
        DeleteObject(nowhere)
    }

    private companion object {
        const val OFF_SCREEN = -32_000

        /** The room a menu is measured in, in dp. */
        const val LARGEST_MENU = 480

        // DwmSetWindowAttribute's.
        const val CLOAK = 13u
        const val DARK = 20u
        const val CORNERS = 33u
        const val SQUARE = 1
        const val ROUND = 2

        /** The acrylic of Windows' menus over what is behind them, as 0xAABBGGRR. */
        const val LIGHT_TINT = 0xD9FCFCFCu
        const val DARK_TINT = 0xF52C2C2Cu
    }
}

/** [window]'s device pixels per dp (GetDpiForWindow, Windows 10 and later). */
internal fun scaleOf(window: HWND): Float {
    val dpi = GetProcAddress(GetModuleHandleW("user32.dll"), "GetDpiForWindow")
        ?.reinterpret<CFunction<(HWND?) -> UInt>>()?.invoke(window) ?: 96u
    return dpi.toFloat() / 96f
}

/**
 * Runs [make], which opens a window that Compose shows as it makes it, keeping the window off the screen and the focus
 * where it is.
 */
private fun withoutActivation(make: () -> Unit) {
    val hook = SetWindowsHookExW(WH_CBT, staticCFunction(::holdBack), null, GetCurrentThreadId())
    try {
        make()
    } finally {
        UnhookWindowsHookEx(hook)
    }
}

private fun holdBack(code: Int, wParam: WPARAM, lParam: LPARAM): LRESULT {
    when (code) {
        HCBT_ACTIVATE -> return 1
        HCBT_CREATEWND -> {
            val made: CPointer<CBT_CREATEWNDW>? = lParam.toCPointer()
            made?.pointed?.lpcs?.pointed?.let {
                it.x = -32_000
                it.y = -32_000
            }
        }
    }
    return CallNextHookEx(null, code, wParam, lParam)
}
