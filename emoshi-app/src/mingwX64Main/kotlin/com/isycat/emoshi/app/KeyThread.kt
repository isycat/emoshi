@file:OptIn(ExperimentalForeignApi::class, ObsoleteWorkersApi::class)

package com.isycat.emoshi.app

import com.isycat.emoshi.Completion
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Session
import com.isycat.emoshi.Suggestions
import kotlin.concurrent.Volatile
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.Worker
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readValue
import kotlinx.cinterop.set
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.toKStringFromUtf16
import kotlinx.cinterop.value
import kotlinx.cinterop.wcstr
import platform.windows.*

/**
 * Follows the keyboard, on a thread of its own. Typing is read as raw input, which Windows hands over after the fact, so
 * emoshi can never hold a key up. Only while the picker is open does it hook the keyboard, to take the arrows, Enter,
 * Tab and Escape.
 */
internal object KeyThread {
    private lateinit var popup: Popup
    private lateinit var report: Report

    /** The thread's window, which raw input, the tray icon and other threads' messages come to. */
    @Volatile
    private var window: HWND? = null

    private val session = Session(EmojiIndex.standard)
    private var published: Suggestions? = null
    private var hook: HHOOK? = null

    /** The key taken and still held down: its repeats and its release are taken too. */
    private var held = 0
    private var followingMouse = false
    private var pointerAtOpening = 0L

    /** Whether the program in front has emoji of its own. */
    private var dodging = false
    private val raw = nativeHeap.alloc<RAWINPUT>()
    private val rawSize = nativeHeap.alloc<UIntVar>()
    private val keyStates = nativeHeap.allocArray<UByteVar>(256)
    private val characters = nativeHeap.allocArray<UShortVar>(8)
    private var trayCreated = 0u
    private var paused = false

    fun start(popup: Popup, report: Report) {
        this.popup = popup
        this.report = report
        Worker.start(name = "emoshi keys").executeAfter { run() }
    }

    /** From the picker, on any thread: the pointer moved onto [item]. */
    fun select(item: Int) = post(SELECT, item)

    /** From the picker, on any thread: [item] was pressed. */
    fun pick(item: Int) = post(PICK, item)

    private fun post(message: Int, item: Int) {
        PostMessageW(window, message.toUInt(), item.toULong(), 0)
    }

    private fun run() = memScoped {
        // The table is read and searched once before the first key needs it.
        EmojiIndex.standard.search("sm", 1)
        trayCreated = RegisterWindowMessageW("TaskbarCreated")
        val instance = GetModuleHandleW(null)
        val windowClass = alloc<WNDCLASSEXW>()
        windowClass.cbSize = sizeOf<WNDCLASSEXW>().toUInt()
        windowClass.lpfnWndProc = staticCFunction(::keyWindow)
        windowClass.hInstance = instance
        windowClass.lpszClassName = CLASS_NAME.wcstr.ptr
        RegisterClassExW(windowClass.ptr)
        window = CreateWindowExW(WS_EX_TOOLWINDOW.toUInt(), CLASS_NAME, "emoshi", WS_POPUP, 0, 0, 0, 0, null, null, instance, null)
        follow(KEYBOARD, true)
        SetWinEventHook(
            EVENT_SYSTEM_FOREGROUND.toUInt(), EVENT_SYSTEM_FOREGROUND.toUInt(), null, staticCFunction(::foregroundChanged),
            0u, 0u, WINEVENT_OUTOFCONTEXT.toUInt(),
        )
        foreground(GetForegroundWindow())
        tray(NIM_ADD)
        val message = alloc<MSG>()
        while (GetMessageW(message.ptr, null, 0u, 0u) > 0) DispatchMessageW(message.ptr)
        tray(NIM_DELETE)
        hook?.let(::UnhookWindowsHookEx)
        onMain { popup.close() }
    }

    fun handle(message: Int, wParam: WPARAM, lParam: LPARAM): Boolean {
        when (message) {
            WM_INPUT -> rawInput(lParam)
            // The picker opening under a pointer at rest is no choice of the person's.
            SELECT -> if (pointer() != pointerAtOpening) {
                session.select(wParam.toInt())
                publish(micros())
            }
            PICK -> {
                session.select(wParam.toInt())
                complete(session.accept())
            }
            UNHOOK -> if (session.suggestions == null && held == 0) unhook()
            TRAY -> if (lParam.toInt() == WM_RBUTTONUP || lParam.toInt() == WM_LBUTTONUP) menu()
            // The taskbar started again, without the icons it had.
            else -> if (trayCreated != 0u && message.toUInt() == trayCreated) tray(NIM_ADD) else return false
        }
        return true
    }

    /** The program in front changed, to [front]. */
    fun foreground(front: HWND?) {
        dodging = program(front)?.lowercase() in PROGRAMS_WITH_EMOJI
        session.cancel()
        publish(micros())
    }

    private fun rawInput(lParam: LPARAM) {
        val start = micros()
        rawSize.value = sizeOf<RAWINPUT>().toUInt()
        val read = GetRawInputData(lParam.toCPointer(), RID_INPUT.toUInt(), raw.ptr, rawSize.ptr, sizeOf<RAWINPUTHEADER>().toUInt())
        if (read == UInt.MAX_VALUE) return
        if (raw.header.dwType == RIM_TYPEMOUSE.toUInt()) {
            if (raw.data.mouse.usButtonFlags.toInt() and MOUSE_PRESSES != 0 && !overPopup()) {
                session.cancel()
                publish(start)
            }
            return
        }
        val key = raw.data.keyboard
        if (key.Flags.toInt() and RI_KEY_BREAK != 0 || key.ExtraInformation.toULong() == OWN_KEYS || dodging) return
        typed(key.VKey.toInt(), key.MakeCode.toUInt(), start)
        report.typing.record(micros() - start)
    }

    private fun typed(key: Int, scanCode: UInt, at: Long) {
        // The hook answers these, before or after they come here.
        if (key == held || session.suggestions != null && takes(key)) return
        when (key) {
            VK_SHIFT, VK_CONTROL, VK_MENU, VK_CAPITAL, VK_LSHIFT, VK_RSHIFT, VK_LCONTROL, VK_RCONTROL, VK_LMENU, VK_RMENU, NO_KEY -> return
            VK_BACK -> if (down(VK_CONTROL)) session.cancel() else session.backspace()
            else -> {
                val char = character(key, scanCode)
                if (char == null) session.cancel() else session.type(char)?.let {
                    complete(it)
                    return
                }
                if (char == ':' && session.active) onMain { popup.startHere() }
            }
        }
        publish(at)
    }

    /** The character [key] types in the program in front; null where it types none (an arrow, a shortcut, an accent alone). */
    private fun character(key: Int, scanCode: UInt): Char? {
        val control = down(VK_CONTROL)
        val alt = down(VK_MENU)
        if (control != alt || down(VK_LWIN) || down(VK_RWIN)) return null
        for ((each, on) in listOf(VK_SHIFT to down(VK_SHIFT), VK_CONTROL to control, VK_MENU to alt)) keyStates[each] = if (on) 0x80u else 0u
        val layout = GetKeyboardLayout(GetWindowThreadProcessId(GetForegroundWindow(), null))
        // Windows 10's flag 4: the keyboard's own state stays, so an accent the person has begun is not lost.
        val count = ToUnicodeEx(key.toUInt(), scanCode, keyStates, characters, 8, 4u, layout)
        val char = characters[0].toInt().toChar()
        return if (count == 1 && char >= ' ') char else null
    }

    /** Tells the picker what changed since it was last told. */
    private fun publish(at: Long) {
        val now = session.suggestions
        if (session.active != followingMouse) {
            followingMouse = session.active
            follow(MOUSE, followingMouse)
        }
        if (now === published) return
        if (published == null) pointerAtOpening = pointer()
        published = now
        if (now == null) {
            if (held == 0) unhook()
            onMain { popup.hide() }
        } else {
            if (hook == null) hook = SetWindowsHookExW(WH_KEYBOARD_LL, staticCFunction(::hookedKey), GetModuleHandleW(null), 0u)
            onMain { popup.show(now, at) }
        }
    }

    private fun complete(completion: Completion?) {
        publish(micros())
        if (completion != null) onMain { insert(completion) }
    }

    /** A key on its way to the program in front; whether the picker takes it. */
    fun hooked(key: KBDLLHOOKSTRUCT): Boolean {
        val start = micros()
        val takes = answer(key)
        report.keys.record(micros() - start)
        return takes
    }

    private fun answer(key: KBDLLHOOKSTRUCT): Boolean {
        val flags = key.flags.toInt()
        if (flags and LLKHF_INJECTED != 0 && key.dwExtraInfo == OWN_KEYS) return false
        val code = key.vkCode.toInt()
        if (flags and LLKHF_UP != 0) {
            if (code != held) return false
            held = 0
            post(UNHOOK, 0)
            return true
        }
        if (session.suggestions == null) {
            // Closed by the key held: its repeats are not the program's.
            if (code == held) return true
            held = 0
            post(UNHOOK, 0)
            return false
        }
        if (!takes(code)) return false
        held = code
        when (code) {
            VK_UP -> session.move(-1)
            VK_DOWN -> session.move(1)
            VK_ESCAPE -> session.close()
            else -> {
                complete(session.accept())
                return true
            }
        }
        publish(micros())
        return true
    }

    private fun takes(key: Int) = when (key) {
        VK_UP, VK_DOWN, VK_RETURN, VK_TAB, VK_ESCAPE ->
            !down(VK_CONTROL) && !down(VK_MENU) && !down(VK_SHIFT) && !down(VK_LWIN) && !down(VK_RWIN)
        else -> false
    }

    private fun unhook() {
        hook?.let(::UnhookWindowsHookEx)
        hook = null
    }

    private fun down(key: Int) = GetAsyncKeyState(key).toInt() and 0x8000 != 0

    private fun overPopup(): Boolean = memScoped {
        val at = alloc<POINT>()
        GetCursorPos(at.ptr)
        WindowFromPoint(at.readValue()) == popup.handle && popup.listHolds(at.x, at.y)
    }

    /** Where the pointer is, both coordinates in one number. */
    private fun pointer(): Long = memScoped {
        val at = alloc<POINT>()
        GetCursorPos(at.ptr)
        (at.x.toLong() shl 32) or at.y.toUInt().toLong()
    }

    /** Starts or stops raw input from the [usage] of the desktop's controls, whichever program is in front. */
    private fun follow(usage: Int, on: Boolean) = memScoped {
        val device = alloc<RAWINPUTDEVICE>()
        device.usUsagePage = 1u
        device.usUsage = usage.toUShort()
        device.dwFlags = (if (on) RIDEV_INPUTSINK else RIDEV_REMOVE).toUInt()
        device.hwndTarget = if (on) window else null
        RegisterRawInputDevices(device.ptr, 1u, sizeOf<RAWINPUTDEVICE>().toUInt())
    }

    /** The file name of [window]'s program. */
    private fun program(window: HWND?): String? = memScoped {
        val id = alloc<UIntVar>()
        GetWindowThreadProcessId(window, id.ptr)
        val process = OpenProcess(QUERY_LIMITED, 0, id.value) ?: return@memScoped null
        val path = allocArray<UShortVar>(LONGEST_PATH)
        val length = alloc<UIntVar>()
        length.value = LONGEST_PATH.toUInt()
        val named = QueryFullProcessImageNameW(process, 0u, path, length.ptr)
        CloseHandle(process)
        if (named == 0) null else path.toKStringFromUtf16().substringAfterLast('\\')
    }

    private fun tray(change: Int) = memScoped {
        val icon = alloc<NOTIFYICONDATAW>()
        icon.cbSize = sizeOf<NOTIFYICONDATAW>().toUInt()
        icon.hWnd = window
        icon.uID = 1u
        icon.uFlags = (NIF_MESSAGE or NIF_ICON or NIF_TIP).toUInt()
        icon.uCallbackMessage = TRAY.toUInt()
        icon.hIcon = LoadIconW(null, IDI_APPLICATION)
        "emoshi".forEachIndexed { at, char -> icon.szTip[at] = char.code.toUShort() }
        icon.szTip["emoshi".length] = 0u
        Shell_NotifyIconW(change.toUInt(), icon.ptr)
    }

    /** Paused, emoshi is told of no key at all. */
    private fun pause(on: Boolean) {
        paused = on
        session.cancel()
        publish(micros())
        follow(KEYBOARD, !on)
    }

    private fun menu() = memScoped {
        val menu = CreatePopupMenu()
        AppendMenuW(menu, MF_STRING.toUInt(), PAUSE.toULong(), if (paused) "Resume" else "Pause")
        AppendMenuW(menu, MF_STRING.toUInt(), TIMINGS.toULong(), "Timings")
        AppendMenuW(menu, MF_STRING.toUInt(), QUIT.toULong(), "Quit")
        val at = alloc<POINT>()
        GetCursorPos(at.ptr)
        // Else the menu stays open when the person clicks elsewhere.
        SetForegroundWindow(window)
        val chosen = TrackPopupMenu(menu, (TPM_RETURNCMD or TPM_NONOTIFY).toUInt(), at.x, at.y, 0, window, null)
        DestroyMenu(menu)
        when (chosen) {
            PAUSE -> pause(!paused)
            TIMINGS -> report.open()
            QUIT -> PostQuitMessage(0)
        }
    }

    /** Programs that offer emoji for shortcodes themselves. */
    private val PROGRAMS_WITH_EMOJI = setOf(
        "slack.exe", "discord.exe", "discordptb.exe", "discordcanary.exe", "ms-teams.exe", "teams.exe", "telegram.exe",
        "whatsapp.exe", "element.exe", "signal.exe", "notion.exe", "zulip.exe", "mattermost.exe",
    )

    private const val CLASS_NAME = "emoshi.keys"
    private const val KEYBOARD = 6
    private const val MOUSE = 2

    /** Sent as part of another key's sequence. */
    private const val NO_KEY = 0xFF
    private const val MOUSE_PRESSES = RI_MOUSE_LEFT_BUTTON_DOWN or RI_MOUSE_RIGHT_BUTTON_DOWN or RI_MOUSE_MIDDLE_BUTTON_DOWN
    private const val QUERY_LIMITED = 0x1000u
    private const val LONGEST_PATH = 1_024
    private const val SELECT = WM_APP + 1
    private const val PICK = WM_APP + 2
    private const val UNHOOK = WM_APP + 3
    private const val TRAY = WM_APP + 4
    private const val TIMINGS = 1
    private const val QUIT = 2
    private const val PAUSE = 3
}

private fun keyWindow(window: HWND?, message: UINT, wParam: WPARAM, lParam: LPARAM): LRESULT {
    val handled = KeyThread.handle(message.toInt(), wParam, lParam)
    // Raw input goes on to the default handling, which lets go of it.
    return if (handled && message.toInt() != WM_INPUT) 0 else DefWindowProcW(window, message, wParam, lParam)
}

private fun hookedKey(code: Int, wParam: WPARAM, lParam: LPARAM): LRESULT {
    val key = lParam.toCPointer<KBDLLHOOKSTRUCT>()
    if (code == HC_ACTION && key != null && KeyThread.hooked(key.pointed)) return 1
    return CallNextHookEx(null, code, wParam, lParam)
}

private fun foregroundChanged(hook: HWINEVENTHOOK?, event: DWORD, window: HWND?, item: LONG, child: LONG, thread: DWORD, time: DWORD) =
    KeyThread.foreground(window)
