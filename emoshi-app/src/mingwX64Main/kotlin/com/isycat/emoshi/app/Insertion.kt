@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import com.isycat.emoshi.Completion
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.sizeOf
import platform.windows.INPUT
import platform.windows.INPUT_KEYBOARD
import platform.windows.KEYEVENTF_EXTENDEDKEY
import platform.windows.KEYEVENTF_KEYUP
import platform.windows.KEYEVENTF_UNICODE
import platform.windows.SendInput
import platform.windows.VK_BACK
import platform.windows.VK_LEFT
import platform.windows.VK_LSHIFT

/** Marks the keys emoshi sends, which it does not follow as typing. */
internal const val OWN_KEYS = 0x656D6F73uL

/** Types [completion] into the program that has the keyboard: what stood there erased, then the text. */
internal fun insert(completion: Completion) {
    val keys = ArrayList<Stroke>()
    repeat(completion.erase) { keys.press(VK_BACK, BACKSPACE_SCAN) }
    if (completion.eraseCluster) {
        // Selected and typed over: programs differ in how many presses of Backspace such an emoji takes.
        keys += Stroke(VK_LSHIFT, SHIFT_SCAN, 0)
        keys.press(VK_LEFT, LEFT_SCAN, KEYEVENTF_EXTENDEDKEY)
        keys += Stroke(VK_LSHIFT, SHIFT_SCAN, KEYEVENTF_KEYUP)
    }
    for (char in completion.text) keys.press(0, char.code, KEYEVENTF_UNICODE)
    send(keys)
}

/** A key that means nothing: Windows opens Start for a Win key that nothing was pressed with. */
internal fun pressNothing() = send(ArrayList<Stroke>().apply { press(MEANINGLESS, 0) })

private class Stroke(val key: Int, val scan: Int, val flags: Int)

private fun MutableList<Stroke>.press(key: Int, scan: Int, flags: Int = 0) {
    this += Stroke(key, scan, flags)
    this += Stroke(key, scan, flags or KEYEVENTF_KEYUP)
}

/** In one call, so no key of the person's comes between them. */
private fun send(strokes: List<Stroke>) = memScoped {
    val inputs = allocArray<INPUT>(strokes.size)
    strokes.forEachIndexed { at, stroke ->
        val input = inputs[at]
        input.type = INPUT_KEYBOARD.toUInt()
        input.ki.wVk = stroke.key.toUShort()
        input.ki.wScan = stroke.scan.toUShort()
        input.ki.dwFlags = stroke.flags.toUInt()
        input.ki.time = 0u
        input.ki.dwExtraInfo = OWN_KEYS
    }
    SendInput(strokes.size.toUInt(), inputs, sizeOf<INPUT>().toInt())
}

private const val BACKSPACE_SCAN = 0x0E
private const val SHIFT_SCAN = 0x2A
private const val LEFT_SCAN = 0x4B
/** A virtual key no keyboard has. */
internal const val MEANINGLESS = 0xE8
