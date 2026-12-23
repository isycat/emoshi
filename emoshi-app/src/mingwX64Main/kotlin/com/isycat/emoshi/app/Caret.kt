@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import platform.windows.ClientToScreen
import platform.windows.GUITHREADINFO
import platform.windows.GetCursorPos
import platform.windows.GetForegroundWindow
import platform.windows.GetGUIThreadInfo
import platform.windows.GetWindowThreadProcessId
import platform.windows.POINT
import windowsextra.accessible_caret

/**
 * Where the person types, on the screen: the system's caret, else the one the program tells screen readers (browsers and
 * programs built on them), else the pointer.
 */
internal fun caretOnScreen(): IntRect = memScoped {
    val foreground = GetForegroundWindow()
    val info = alloc<GUITHREADINFO>()
    info.cbSize = sizeOf<GUITHREADINFO>().toUInt()
    if (GetGUIThreadInfo(GetWindowThreadProcessId(foreground, null), info.ptr) != 0) {
        val caret = info.rcCaret
        if (info.hwndCaret != null && caret.bottom > caret.top) {
            val corner = alloc<POINT>()
            corner.x = caret.left
            corner.y = caret.top
            ClientToScreen(info.hwndCaret, corner.ptr)
            return@memScoped IntRect(IntOffset(corner.x, corner.y), IntSize(caret.right - caret.left, caret.bottom - caret.top))
        }
        val told = allocArray<IntVar>(4)
        if (accessible_caret(info.hwndFocus ?: foreground, told) != 0) {
            return@memScoped IntRect(IntOffset(told[0], told[1]), IntSize(told[2], told[3]))
        }
    }
    val pointer = alloc<POINT>()
    GetCursorPos(pointer.ptr)
    IntRect(IntOffset(pointer.x, pointer.y), IntSize.Zero)
}
