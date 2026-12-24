@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import kotlinx.cinterop.ExperimentalForeignApi
import platform.windows.*

/** Keys pressed together: [key], a virtual key, with [modifiers], RegisterHotKey's. */
internal data class KeyCombination(val modifiers: Int, val key: Int) {
    /** As the preferences show it, "Ctrl + Shift + ;"; null for a key without a name. */
    override fun toString(): String =
        (MODIFIERS.filter { modifiers and it.second != 0 }.map { it.first } + (nameOf(key) ?: "")).joinToString(" + ")

    /** Whether the person may have it for the picker: alone, a key that types is still needed for typing. */
    val usable: Boolean get() = nameOf(key) != null && (modifiers and MOD_SHIFT.inv() != 0 || key in VK_F1..VK_F24)

    companion object {
        private val MODIFIERS = listOf("Ctrl" to MOD_CONTROL, "Alt" to MOD_ALT, "Shift" to MOD_SHIFT, "Win" to MOD_WIN)

        private val NAMED = mapOf(
            "Space" to VK_SPACE, "Tab" to VK_TAB, "Enter" to VK_RETURN, "Backspace" to VK_BACK, "Insert" to VK_INSERT,
            "Delete" to VK_DELETE, "Home" to VK_HOME, "End" to VK_END, "Page up" to VK_PRIOR, "Page down" to VK_NEXT,
            "Up" to VK_UP, "Down" to VK_DOWN, "Left" to VK_LEFT, "Right" to VK_RIGHT, "Pause" to VK_PAUSE,
        ) + (1..24).associate { "F$it" to VK_F1 + it - 1 }

        /** The combination [text] names, on the keyboard layout in use; null where it names none. */
        fun parse(text: String): KeyCombination? {
            val parts = text.split(" + ").map(String::trim)
            val modifiers = parts.dropLast(1).map { part -> MODIFIERS.find { it.first.equals(part, ignoreCase = true) }?.second ?: return null }
            val name = parts.last()
            val key = NAMED.entries.find { it.key.equals(name, ignoreCase = true) }?.value
                ?: name.singleOrNull()?.let { VkKeyScanW(it.lowercaseChar().code.toUShort()).toInt() }?.takeIf { it != -1 }?.and(0xFF)
                ?: return null
            return KeyCombination(modifiers.fold(0, Int::or), key)
        }

        private fun nameOf(key: Int): String? = NAMED.entries.find { it.value == key }?.key
            // Without the mark of a key that only puts an accent on the next.
            ?: (MapVirtualKeyW(key.toUInt(), MAPVK_VK_TO_CHAR.toUInt()).toInt() and 0xFFFF).toChar().takeIf { it > ' ' }?.uppercase()
    }
}
