@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.DesktopNativeMainThread
import androidx.compose.ui.window.NativeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.renderWindows
import com.isycat.emoshi.Suggestions
import com.isycat.emoshi.picker.SuggestionList
import com.isycat.emoshi.picker.SuggestionListSize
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

/** Runs [work] on the main thread, which owns the picker's window. */
internal fun onMain(work: () -> Unit) = DesktopNativeMainThread.dispatcher.dispatch(EmptyCoroutineContext, Runnable(work))

/**
 * The picker's window: over every other, never with the keyboard's focus, and made once, so showing it is only drawing
 * and placing it. While closed it is cloaked (kept by the compositor, not on the screen). The main thread owns it.
 */
internal class Popup(private val report: Report) {
    private lateinit var window: NativeWindow
    private var shown by mutableStateOf<Suggestions?>(null)
    private var open = false
    private var cloaked = false
    private var caret = IntRect.Zero

    val handle: HWND get() = window.id.toLong().toCPointer()!!

    fun open() {
        val style = dittoStyle()
        withoutActivation {
            Window("emoshi") {
                this@Popup.window = this.window
                shown?.let { suggestions ->
                    SuggestionList(
                        suggestions,
                        onSelect = { KeyThread.select(it) },
                        onPick = { KeyThread.pick(it) },
                        Modifier.padding(SuggestionListSize.shadow),
                        style,
                    )
                }
            }
        }
        cloak(true)
        SetWindowLongPtrW(handle, GWL_STYLE, (WS_POPUP or WS_VISIBLE.toUInt()).toLong())
        SetWindowLongPtrW(handle, GWL_EXSTYLE, (WS_EX_NOACTIVATE or WS_EX_TOOLWINDOW or WS_EX_TOPMOST).toLong())
        transparent()
        SetWindowPos(handle, HWND_TOPMOST, OFF_SCREEN, OFF_SCREEN, 1, 1, (SWP_NOACTIVATE or SWP_FRAMECHANGED).toUInt())
    }

    /** A shortcode starts where the person types now: the picker opens there. */
    fun startHere() {
        caret = caretOnScreen()
    }

    /** Whether [x], [y] on the screen is on the list itself, not on its shadow. Any thread may ask. */
    fun listHolds(x: Int, y: Int): Boolean = memScoped {
        val window = alloc<RECT>()
        GetWindowRect(handle, window.ptr)
        val room = shadow(scale())
        x in window.left + room.left until window.right - room.right && y in window.top + room.top until window.bottom - room.bottom
    }

    /** Shows [suggestions], found at a key typed at [typedAt] ([micros]). */
    fun show(suggestions: Suggestions, typedAt: Long) {
        open = true
        change(suggestions)
        // Compose has queued its work for the change by now: the window takes its new size and picture in one frame.
        onMain {
            if (!open) return@onMain
            place(shown?.items?.size ?: return@onMain)
            renderWindows()
            if (cloaked) {
                DwmFlush()
                cloak(false)
                report.showing.record(micros() - typedAt)
            }
        }
    }

    fun hide() {
        open = false
        cloak(true)
        SetWindowPos(handle, null, OFF_SCREEN, OFF_SCREEN, 0, 0, (SWP_NOACTIVATE or SWP_NOSIZE or SWP_NOZORDER).toUInt())
        change(null)
    }

    private fun change(suggestions: Suggestions?) {
        shown = suggestions
        Snapshot.sendApplyNotifications()
    }

    fun close() = window.close()

    /** Under the caret, or over it where the screen ends first, within its monitor's work area. */
    private fun place(items: Int) = memScoped {
        val at = alloc<POINT>()
        at.x = caret.left
        at.y = caret.top
        val monitor = alloc<MONITORINFO>()
        monitor.cbSize = sizeOf<MONITORINFO>().toUInt()
        GetMonitorInfoW(MonitorFromPoint(at.readValue(), MONITOR_DEFAULTTONEAREST.toUInt()), monitor.ptr)
        val area = monitor.rcWork
        // On the caret's monitor first: its scale, which the size follows, is the window's only once it is there.
        if (cloaked) SetWindowPos(handle, HWND_TOPMOST, area.left, area.top, 0, 0, (SWP_NOACTIVATE or SWP_NOSIZE).toUInt())
        val scale = scale()
        val size = SuggestionListSize.of(items)
        val shadow = shadow(scale)
        val gap = (GAP * scale).roundToInt()
        val width = (size.width.value * scale).roundToInt()
        val height = (size.height.value * scale).roundToInt()
        val listLeft = (caret.left - (TEXT_INSET * scale).roundToInt()).coerceIn(area.left, maxOf(area.left, area.right - width))
        val below = caret.bottom + gap
        val listTop = if (below + height <= area.bottom) below else caret.top - gap - height
        SetWindowPos(
            handle, HWND_TOPMOST, listLeft - shadow.left, listTop - shadow.top,
            width + shadow.left + shadow.right, height + shadow.top + shadow.bottom, SWP_NOACTIVATE.toUInt(),
        )
    }

    /** The room round the list for its shadow, in pixels. */
    private fun shadow(scale: Float): IntRect = SuggestionListSize.shadow.let {
        fun pixels(size: Dp) = (size.value * scale).roundToInt()
        IntRect(
            pixels(it.calculateLeftPadding(LayoutDirection.Ltr)), pixels(it.calculateTopPadding()),
            pixels(it.calculateRightPadding(LayoutDirection.Ltr)), pixels(it.calculateBottomPadding()),
        )
    }

    /** The window's device pixels per dp (GetDpiForWindow, Windows 10 and later). */
    private fun scale(): Float {
        val dpi = GetProcAddress(GetModuleHandleW("user32.dll"), "GetDpiForWindow")
            ?.reinterpret<CFunction<(HWND?) -> UInt>>()?.invoke(handle) ?: 96u
        return dpi.toFloat() / 96f
    }

    private fun cloak(on: Boolean) = memScoped {
        cloaked = on
        val value = alloc<IntVar>()
        value.value = if (on) 1 else 0
        DwmSetWindowAttribute(handle, DWMWA_CLOAK, value.ptr, sizeOf<IntVar>().toUInt())
    }

    /** What the picker leaves undrawn shows what is behind: the compositor blends the window by its alpha. */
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
        const val GAP = 4f

        /** The list starts this far left of the colon. */
        const val TEXT_INSET = 10f
        const val OFF_SCREEN = -32_000
        const val DWMWA_CLOAK = 13u
    }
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
