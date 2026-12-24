@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.windows.*

/** emoshi's icon by the clock. [window]'s thread owns it, and hears of presses on it as [message]. */
internal class Tray(private val window: HWND?, private val message: Int) {
    private var icon: HICON? = null

    /** Puts the icon there, faint while emoshi is paused. */
    fun show(paused: Boolean) {
        val old = icon
        icon = markIcon(GetSystemMetrics(SM_CXSMICON), if (paused) FAINT else 1f)
        if (old == null || !tell(NIM_MODIFY)) tell(NIM_ADD)
        old?.let(::DestroyIcon)
    }

    /** The taskbar started again, without the icons it had. */
    fun showAgain() = tell(NIM_ADD)

    fun remove() {
        tell(NIM_DELETE)
        icon?.let(::DestroyIcon)
        icon = null
    }

    private fun tell(change: Int): Boolean = memScoped {
        val data = alloc<NOTIFYICONDATAW>()
        data.cbSize = sizeOf<NOTIFYICONDATAW>().toUInt()
        data.hWnd = window
        data.uID = 1u
        data.uFlags = (NIF_MESSAGE or NIF_ICON or NIF_TIP).toUInt()
        data.uCallbackMessage = message.toUInt()
        data.hIcon = icon
        "emoshi".forEachIndexed { at, char -> data.szTip[at] = char.code.toUShort() }
        data.szTip["emoshi".length] = 0u
        Shell_NotifyIconW(change.toUInt(), data.ptr) != 0
    }

    private companion object {
        const val FAINT = .4f
    }
}

/** emoshi's mark [side] pixels across as a Windows icon. */
internal fun markIcon(side: Int, alpha: Float = 1f): HICON? = memScoped {
    val bitmap = ImageBitmap(side, side)
    val size = Size(side.toFloat(), side.toFloat())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), size) { with(Mark) { draw(size, alpha) } }
    val pixels = IntArray(side * side).also { bitmap.readPixels(it) }
    // ARGB in a little-endian Int is B, G, R, A in memory, a 32-bit icon's own order.
    val color = pixels.usePinned { CreateBitmap(side, side, 1u, 32u, it.addressOf(0)) }
    val mask = CreateBitmap(side, side, 1u, 1u, null)
    val info = alloc<ICONINFO>()
    info.fIcon = 1
    info.hbmColor = color
    info.hbmMask = mask
    val made = CreateIconIndirect(info.ptr)
    DeleteObject(color)
    DeleteObject(mask)
    made
}
