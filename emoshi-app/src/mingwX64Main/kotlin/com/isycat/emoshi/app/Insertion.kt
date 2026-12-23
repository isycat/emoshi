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
import platform.windows.KEYEVENTF_KEYUP
import platform.windows.KEYEVENTF_UNICODE
import platform.windows.SendInput
import platform.windows.VK_BACK

/** Marks the keys emoshi sends, which it does not follow as typing. */
internal const val OWN_KEYS = 0x656D6F73uL

/** Types [completion] into the program that has the keyboard: what was typed erased, then the emoji. */
internal fun insert(completion: Completion) = memScoped {
    val presses = completion.erase + completion.text.length
    // In one call, so no key of the person's comes between them.
    val inputs = allocArray<INPUT>(presses * 2)
    for (press in 0 until presses) {
        for (up in 0..1) {
            val input = inputs[press * 2 + up]
            input.type = INPUT_KEYBOARD.toUInt()
            var flags = if (up == 1) KEYEVENTF_KEYUP else 0
            if (press < completion.erase) {
                input.ki.wVk = VK_BACK.toUShort()
                input.ki.wScan = BACKSPACE_SCAN
            } else {
                input.ki.wVk = 0u
                input.ki.wScan = completion.text[press - completion.erase].code.toUShort()
                flags = flags or KEYEVENTF_UNICODE
            }
            input.ki.dwFlags = flags.toUInt()
            input.ki.time = 0u
            input.ki.dwExtraInfo = OWN_KEYS
        }
    }
    SendInput((presses * 2).toUInt(), inputs, sizeOf<INPUT>().toInt())
}

private const val BACKSPACE_SCAN: UShort = 0x0Eu
