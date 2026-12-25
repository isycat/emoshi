@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import com.isycat.emoshi.Completion
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKStringFromUtf16
import kotlinx.cinterop.toLong
import kotlinx.cinterop.value
import kotlinx.cinterop.wcstr
import platform.windows.*

/** Marks the keys emoshi sends, which it does not follow as typing. */
internal const val OWN_KEYS = 0x656D6F73uL

/**
 * Puts [completion] into the program that has the keyboard: what stood there erased, then the text. Windows' own text fields
 * take it whole; for any other it is typed. Then does [then].
 */
internal fun insert(completion: Completion, then: () -> Unit = {}) {
    if (replaceInField(completion)) {
        Insertions.whole++
        return then()
    }
    Insertions.typed++
    val keys = ArrayList<Stroke>()
    repeat(completion.erase) { keys.press(VK_BACK, BACKSPACE_SCAN) }
    if (completion.eraseCluster) {
        // Selected and typed over: programs differ in how many presses of Backspace such an emoji takes.
        keys += Stroke(VK_LSHIFT, SHIFT_SCAN, 0)
        keys.press(VK_LEFT, LEFT_SCAN, KEYEVENTF_EXTENDEDKEY)
        keys += Stroke(VK_LSHIFT, SHIFT_SCAN, KEYEVENTF_KEYUP)
    }
    for (char in completion.text) keys.press(0, char.code, KEYEVENTF_UNICODE)
    KeyThread.type(keys, then)
}

/** How often each way was taken, for the report. */
internal object Insertions {
    var whole = 0
    var typed = 0
}

/**
 * Has the text field with the keyboard replace what stands before its caret itself, where it is one of Windows' own (Notepad's
 * is), which lose or part the halves of an emoji typed at them. False, with nothing changed, where it is another kind, or does
 * not show what is to be replaced.
 */
private fun replaceInField(completion: Completion): Boolean = memScoped {
    val field = focus() ?: return@memScoped false
    val name = allocArray<UShortVar>(LONGEST_CLASS)
    GetClassNameW(field, name, LONGEST_CLASS)
    val kind = name.toKStringFromUtf16()
    if (!kind.equals("Edit", ignoreCase = true) && !kind.startsWith("RichEdit", ignoreCase = true)) return@memScoped false
    val start = alloc<UIntVar>()
    val end = alloc<UIntVar>()
    val replaced = completion.replaced
    // The key typed last may not have come to it yet.
    for (attempt in 0 until TRIES) {
        if (attempt > 0) Sleep(1u)
        start.value = UInt.MAX_VALUE
        end.value = UInt.MAX_VALUE
        ask(field, EM_GETSEL, start.ptr.toLong().toULong(), end.ptr.toLong()) ?: return@memScoped false
        if (end.value == UInt.MAX_VALUE) return@memScoped false
        if (replaced.isEmpty()) break
        if (start.value == end.value && before(field, end.value.toInt(), replaced.length).equals(replaced, ignoreCase = true)) break
        if (attempt == TRIES - 1) return@memScoped false
    }
    if (replaced.isNotEmpty()) {
        ask(field, EM_SETSEL, (end.value - replaced.length.toUInt()).toULong(), end.value.toLong()) ?: return@memScoped false
    }
    // 1: it can be undone.
    ask(field, EM_REPLACESEL, 1u, completion.text.wcstr.ptr.toLong()) != null
}

/** The [count] characters before [caret] in [field], as far as they are on the caret's line. */
private fun MemScope.before(field: HWND, caret: Int, count: Int): String {
    val line = ask(field, EM_LINEFROMCHAR, caret.toULong(), 0) ?: return ""
    val at = caret - (ask(field, EM_LINEINDEX, line.toULong(), 0) ?: return "").toInt()
    if (at < count || at > LONGEST_LINE) return ""
    val text = allocArray<UShortVar>(LONGEST_LINE + 1)
    // How much there is room for goes in the first character's place.
    text[0] = LONGEST_LINE.toUShort()
    val length = ask(field, EM_GETLINE, line.toULong(), text.toLong())?.toInt() ?: return ""
    if (at > length) return ""
    return CharArray(count) { text[at - count + it].toInt().toChar() }.concatToString()
}

/** What [field] answers to [message]; null where it does not in time. */
private fun MemScope.ask(field: HWND, message: Int, wParam: WPARAM, lParam: LPARAM): LRESULT? {
    val answer = alloc<ULongVar>()
    val answered = SendMessageTimeoutW(field, message.toUInt(), wParam, lParam, SMTO_ABORTIFHUNG.toUInt(), LONGEST_ANSWER, answer.ptr.reinterpret())
    return if (answered == 0L) null else answer.value.toLong()
}

/** The window that has the keyboard. */
private fun focus(): HWND? = memScoped {
    val front = GetForegroundWindow()
    val info = alloc<GUITHREADINFO>()
    info.cbSize = sizeOf<GUITHREADINFO>().toUInt()
    if (GetGUIThreadInfo(GetWindowThreadProcessId(front, null), info.ptr) != 0) info.hwndFocus ?: front else front
}

/** A key that means nothing: Windows opens Start for a Win key that nothing was pressed with. */
internal fun pressNothing() = send(ArrayList<Stroke>().apply { press(MEANINGLESS, 0) })

/** Has Windows let emoshi bring a window of its own to the front, which it does for whoever sent it input last: a mouse that does not move. */
internal fun mayComeToFront() = memScoped {
    val input = alloc<INPUT>()
    input.type = INPUT_MOUSE.toUInt()
    input.mi.dwExtraInfo = OWN_KEYS
    SendInput(1u, input.ptr, sizeOf<INPUT>().toInt())
}

internal class Stroke(val key: Int, val scan: Int, val flags: Int)

private fun MutableList<Stroke>.press(key: Int, scan: Int, flags: Int = 0) {
    this += Stroke(key, scan, flags)
    this += Stroke(key, scan, flags or KEYEVENTF_KEYUP)
}

/** In one call, so no key of the person's comes between them. */
internal fun send(strokes: List<Stroke>) = memScoped {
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
private const val LONGEST_CLASS = 64

/** In characters; a longer line's emoji is typed. */
private const val LONGEST_LINE = 8_192

/** Each a millisecond or so apart. */
private const val TRIES = 15

/** In milliseconds. */
private const val LONGEST_ANSWER = 50u

/** A virtual key no keyboard has. */
private const val MEANINGLESS = 0xE8
