@file:OptIn(ExperimentalForeignApi::class, ObsoleteWorkersApi::class)

package com.isycat.emoshi.app

import com.isycat.emoshi.Completion
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Session
import com.isycat.emoshi.Settings
import com.isycat.emoshi.Suggestions
import com.isycat.emoshi.Where
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.Worker
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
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
import kotlinx.cinterop.toLong
import kotlinx.cinterop.value
import kotlinx.cinterop.wcstr
import platform.windows.*
import windowsextra.follow_session
import windowsextra.hides_typing

/**
 * Follows the keyboard, on a thread of its own. Typing is read as raw input, which Windows hands over after the fact, so
 * emoshi can never hold a key up. Only while it has a use for a key itself does it hook the keyboard: for the arrows,
 * Enter, Tab and Escape while it offers emoji, for all of them while the full picker is open, and for the Backspace that
 * may follow an emoji it put in.
 */
internal object KeyThread {
    /** What the person chose, and the emoji's names by it. */
    class Config(val settings: Settings, val index: EmojiIndex)

    private class Typing(val keys: List<Stroke>, val then: () -> Unit)

    private lateinit var app: Emoshi
    private lateinit var report: Report
    private lateinit var tray: Tray

    /** The thread's window, which raw input, the tray icon and other threads' messages come to. */
    @Volatile
    private var window: HWND? = null

    // Handed over by other threads, each with a message that says so.
    @Volatile
    private lateinit var config: Config

    @Volatile
    private var answered: Place? = null

    @Volatile
    private var asker: ((String?) -> Unit)? = null

    /** Where the person types, as far as known. */
    @Volatile
    var place: Place? = null
        private set

    private lateinit var session: Session
    private lateinit var settings: Settings
    private var front: HWND? = null

    /** Whether emoshi works where the person types; null until that is found out. */
    private var works: Boolean? = null
    private var published: Suggestions? = null
    private var pickerOpen = false
    private var menuOpen = false

    /** When the menu was opened. */
    private var menuOpenedAt = 0L

    /** When the tray icon was last pressed, and where the pointer was. */
    private var trayPressedAt = 0L
    private var trayPressedWhere = 0L

    /** Whether that press was the second of a double-click, whose release opens no menu. */
    private var trayDoubled = false
    private var paused = false
    private var hotkey: KeyCombination? = null

    /** Told the keys pressed next, for the preferences. */
    private var asking: ((String?) -> Unit)? = null
    private var hook: HHOOK? = null

    /** The keys pressed since the hook last heard of one. */
    private var unheard = 0

    /** When the person last did something that emoshi hears of. */
    private var lastSeen = micros()

    /** The keys taken and still held down: their repeats and their releases are taken too. */
    private val held = BooleanArray(256)
    private var heldCount = 0

    /** When each was last heard of. */
    private val heldAt = LongArray(256)

    /** Whether the hook is being answered, which is no time to take it away. */
    private var answering = false
    private var followingMouse = false
    private var pointerAtOpening = 0L
    private val raw = nativeHeap.alloc<RAWINPUT>()
    private val rawSize = nativeHeap.alloc<UIntVar>()
    private val keyStates = nativeHeap.allocArray<UByteVar>(256)
    private val characters = nativeHeap.allocArray<UShortVar>(8)
    private var trayCreated = 0u

    fun start(app: Emoshi, report: Report) {
        this.app = app
        this.report = report
        config = app.config
        Places.start()
        Worker.start(name = "emoshi keys").executeAfter { run() }
    }

    // From the other threads.

    /** The pointer moved onto [item] of the suggestions. */
    fun select(item: Int) = post(SELECT, item)

    /** [item] of the suggestions was pressed. */
    fun pick(item: Int) = post(PICK, item)

    /** A menu was chosen from: it is closed, and nothing is offered any more for what was typed. */
    fun menuChosen() = post(CHOSEN)
    fun pickerClosed() = post(PICKER_CLOSED)
    fun menuOpened() = post(MENU_OPENED)
    fun pause(on: Boolean) = post(PAUSE, if (on) 1 else 0)
    fun quit() = post(QUIT)

    /** Types [keys] into the program in front, then does [then] on the main thread. */
    fun type(keys: List<Stroke>, then: () -> Unit) {
        val kept = StableRef.create(Typing(keys, then))
        if (PostMessageW(window, TYPE.toUInt(), 0u, kept.asCPointer().toLong()) == 0) kept.dispose()
    }

    fun configure(config: Config) {
        this.config = config
        post(CONFIGURE)
    }

    fun answer(place: Place) {
        answered = place
        post(PLACE)
    }

    /** Tells [answer] the next keys pressed together, or null for Escape; without one, stops waiting for them. */
    fun askKeys(answer: ((String?) -> Unit)?) {
        asker = answer
        post(ASK_KEYS)
    }

    private fun post(message: Int, item: Int = 0) {
        PostMessageW(window, message.toUInt(), item.toULong(), 0)
    }

    private fun run() = memScoped {
        SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_HIGHEST)
        session = Session(config.index)
        session.takesCommands = true
        // The names are searched once before the first key needs them.
        config.index.search("sm", 1)
        trayCreated = RegisterWindowMessageW("TaskbarCreated")
        val instance = GetModuleHandleW(null)
        val windowClass = alloc<WNDCLASSEXW>()
        windowClass.cbSize = sizeOf<WNDCLASSEXW>().toUInt()
        windowClass.lpfnWndProc = staticCFunction(::keyWindow)
        windowClass.hInstance = instance
        windowClass.lpszClassName = CLASS_NAME.wcstr.ptr
        RegisterClassExW(windowClass.ptr)
        window = CreateWindowExW(WS_EX_TOOLWINDOW.toUInt(), CLASS_NAME, "emoshi", WS_POPUP, 0, 0, 0, 0, null, null, instance, null)
        tray = Tray(window, TRAY)
        tray.show(paused = false)
        follow(KEYBOARD, true)
        follow_session(window)
        SetWinEventHook(
            EVENT_SYSTEM_FOREGROUND.toUInt(), EVENT_SYSTEM_FOREGROUND.toUInt(), null, staticCFunction(::foregroundChanged),
            0u, 0u, WINEVENT_OUTOFCONTEXT.toUInt(),
        )
        front = GetForegroundWindow()
        takeConfig()
        val message = alloc<MSG>()
        while (GetMessageW(message.ptr, null, 0u, 0u) > 0) DispatchMessageW(message.ptr)
        tray.remove()
        hook?.let(::UnhookWindowsHookEx)
        onMain { app.quit() }
    }

    fun handle(message: Int, wParam: WPARAM, lParam: LPARAM): Boolean {
        when (message) {
            WM_INPUT -> rawInput(lParam)
            WM_HOTKEY -> togglePicker()
            WM_POWERBROADCAST -> {
                if (wParam.toInt() == PBT_APMRESUMEAUTOMATIC) wake()
                return false
            }
            SESSION_CHANGED -> if (wParam.toInt() in SESSION_RETURNS) wake()
            // The picker opening under a pointer at rest is no choice of the person's.
            SELECT -> if (pointer() != pointerAtOpening) {
                session.select(wParam.toInt())
                publish(micros())
            }
            PICK -> {
                session.select(wParam.toInt())
                complete(session.accept())
            }
            CHOSEN -> {
                menuOpen = false
                cancel(micros())
            }
            PICKER_CLOSED -> {
                pickerOpen = false
                settle()
            }
            MENU_OPENED -> menuOpens()
            SETTLE -> settle()
            CONFIGURE -> takeConfig()
            PLACE -> answered?.let(::take)
            ASK_KEYS -> {
                asking = asker
                settle()
            }
            PAUSE -> pauseNow(wParam.toInt() != 0)
            QUIT -> PostQuitMessage(0)
            TYPE -> lParam.toCPointer<ByteVar>()?.asStableRef<Typing>()?.let {
                typeUnhooked(it.get().keys)
                onMain(it.get().then)
                it.dispose()
            }
            TRAY -> tray(lParam.toInt())
            else -> if (trayCreated != 0u && message.toUInt() == trayCreated) tray.showAgain() else return false
        }
        return true
    }

    /** What the mouse did on the tray icon: a click opens the menu, a double-click the preferences. */
    private fun tray(did: Int) {
        when (did) {
            WM_LBUTTONDOWN -> {
                trayPressedAt = micros()
                trayPressedWhere = pointer()
                trayDoubled = false
            }
            WM_LBUTTONDBLCLK -> trayDoubleClicked()
            WM_LBUTTONUP -> if (!trayDoubled) openTrayMenu()
            WM_RBUTTONUP -> openTrayMenu()
        }
    }

    private fun openTrayMenu() {
        // Before it is drawn: the mouse is followed by the time a second click comes.
        menuOpens()
        val paused = paused
        onMain { app.openTrayMenu(paused) }
    }

    private fun trayDoubleClicked() {
        trayDoubled = true
        if (menuOpen) closeMenu()
        onMain { app.openPreferences() }
    }

    private fun menuOpens() {
        menuOpen = true
        menuOpenedAt = micros()
        settle()
    }

    private fun takeConfig() {
        val keysBefore = if (hotkey == null) null else settings.keys
        settings = config.settings
        session.index = config.index
        session.suggests = settings.suggests
        session.finishes = settings.finishes
        session.replacesSmileys = settings.replacesSmileys
        session.tone = settings.tone
        if (settings.keys != keysBefore) registerKeys()
        findPlace()
        cancel(micros())
    }

    /** Has Windows tell of the keys that open the picker, unless paused. */
    private fun registerKeys() {
        hotkey?.let { UnregisterHotKey(window, PICKER_KEYS) }
        hotkey = null
        if (paused) return
        val keys = KeyCombination.parse(settings.keys)
        val got = keys != null && RegisterHotKey(window, PICKER_KEYS, (keys.modifiers or MOD_NOREPEAT).toUInt(), keys.key.toUInt()) != 0
        if (got) hotkey = keys
        onMain { app.keysTaken = !got }
    }

    /** Paused, emoshi is told of no key at all. */
    private fun pauseNow(on: Boolean) {
        paused = on
        cancel(micros())
        closePicker()
        follow(KEYBOARD, !on)
        registerKeys()
        settle()
        tray.show(on)
    }

    /** The program in front changed, to [front]. */
    fun foreground(front: HWND?) {
        this.front = front
        seen(micros())
        for (key in held.indices) if (held[key]) letGo(key)
        if (menuOpen && leavesMenu()) closeMenu()
        if (pickerOpen) closePicker()
        asking?.let { answer -> onMain { answer(null) } }
        asking = null
        findPlace()
        cancel(micros())
    }

    /**
     * Whether the person has turned away from the menu, now that another program is in front. Pressing the tray icon
     * brings the taskbar there, of which Windows may tell only after the menu has opened, and the taskbar's list of hidden
     * icons may close, and so leave the front, just as the menu is pressed.
     */
    private fun leavesMenu(): Boolean = memScoped {
        if (micros() - menuOpenedAt < MENU_SETTLES) return@memScoped false
        val point = alloc<POINT>()
        GetCursorPos(point.ptr)
        !app.menuHolds(point.x, point.y)
    }

    /** Until the answer comes nothing is offered. */
    private fun findPlace() {
        works = null
        Places.ask(front, settings.where)
    }

    private fun take(place: Place) {
        if (place.window != front) return
        this.place = place
        works = settings.where.worksIn(place.program, place.site, place.page)
        publish(micros())
    }

    private fun rawInput(lParam: LPARAM) {
        val start = micros()
        rawSize.value = sizeOf<RAWINPUT>().toUInt()
        val read = GetRawInputData(lParam.toCPointer(), RID_INPUT.toUInt(), raw.ptr, rawSize.ptr, sizeOf<RAWINPUTHEADER>().toUInt())
        if (read == UInt.MAX_VALUE) return
        if (raw.header.dwType == RIM_TYPEMOUSE.toUInt()) {
            if (raw.data.mouse.usButtonFlags.toInt() and MOUSE_PRESSES != 0) pressed(start)
            return
        }
        val key = raw.data.keyboard
        if (key.Flags.toInt() and RI_KEY_BREAK != 0 || key.ExtraInformation.toULong() == OWN_KEYS) return
        seen(start)
        // Windows drops a hook without a word where it was answered late: then keys come here that it never heard of.
        if (hook != null && ++unheard >= MOST_UNHEARD) renewHook()
        // Off in this program, whatever it shows.
        if (works == false && !inBrowser()) return
        typed(key.VKey.toInt(), key.MakeCode.toUInt(), start)
        report.typing.record(micros() - start)
    }

    /** The person did something: after a long rest, emoshi is made ready before it is needed. */
    private fun seen(at: Long) {
        val rested = at - lastSeen > LONG_REST
        lastSeen = at
        if (rested) wake()
    }

    /** The person is back, or about to be: what a picker needs is brought back to memory, and the hook made sure of. */
    private fun wake() {
        lastSeen = micros()
        report.rests++
        renewHook()
        config.index.search("sm", 1)
        onMain { app.rehearse() }
    }

    /**
     * Windows stops at a hook for every key sent, also at the one of who sends them: the halves of an emoji would come to the
     * program one by one, with gaps in which it may take the first for all there is. Without the hook they come all at once.
     */
    private fun typeUnhooked(keys: List<Stroke>) {
        hook?.let(::UnhookWindowsHookEx)
        hook = null
        send(keys)
        settle()
    }

    private fun renewHook() {
        unheard = 0
        if (hook == null || answering) return
        hook?.let(::UnhookWindowsHookEx)
        hook = null
        settle()
    }

    /** A button of the mouse was pressed: anywhere but on emoshi's own, it moves the caret. */
    private fun pressed(at: Long) = memScoped {
        val point = alloc<POINT>()
        GetCursorPos(point.ptr)
        if (menuOpen) {
            if (onTrayAgain(at, point)) return@memScoped trayDoubleClicked()
            if (app.menuHolds(point.x, point.y)) return@memScoped
            closeMenu()
        }
        if (app.pickerHolds(point.x, point.y)) return@memScoped
        if (pickerOpen) closePicker()
        cancel(at)
    }

    /** Whether a press [at], at [point], makes a double-click on the tray icon, though the menu's shadow lies over it by now. */
    private fun onTrayAgain(at: Long, point: POINT): Boolean = memScoped {
        if (trayDoubled || at - trayPressedAt > GetDoubleClickTime().toLong() * 1_000) return@memScoped false
        val aside = abs(point.x - (trayPressedWhere shr 32).toInt()) * 2
        val along = abs(point.y - trayPressedWhere.toInt()) * 2
        if (aside > GetSystemMetrics(SM_CXDOUBLECLK) || along > GetSystemMetrics(SM_CYDOUBLECLK)) return@memScoped false
        // Where it is not, the icon hears of the press itself.
        val process = alloc<UIntVar>()
        GetWindowThreadProcessId(WindowFromPoint(point.readValue()), process.ptr)
        process.value == GetCurrentProcessId()
    }

    private fun cancel(at: Long) {
        session.cancel()
        publish(at)
    }

    private fun typed(key: Int, scanCode: UInt, at: Long) {
        // The hook answers these, before or after they come here.
        if (key !in held.indices || isHeld(key) || pickerOpen || asking != null || published != null && takes(key)) return
        if (key == VK_BACK && hook != null && restores()) return
        when (key) {
            VK_SHIFT, VK_CONTROL, VK_MENU, VK_CAPITAL, VK_LSHIFT, VK_RSHIFT, VK_LCONTROL, VK_RCONTROL, VK_LMENU, VK_RMENU, NO_KEY -> return
            VK_BACK -> if (down(VK_CONTROL)) session.cancel() else session.backspace()
            else -> {
                val char = character(key, scanCode)
                if (char == null) session.cancel() else session.type(char)?.let {
                    complete(it)
                    return
                }
                if (char == ':' && session.active) shortcodeStarts()
            }
        }
        publish(at)
    }

    private fun shortcodeStarts() {
        // What is typed into a password's field is not to be shown.
        if (hides_typing() != 0 || isFullScreen(GetForegroundWindow())) return session.cancel()
        onMain { app.typingStarts() }
        // The browser may show another site by now.
        if (inBrowser() && settings.where.asksForSite()) findPlace()
    }

    private fun inBrowser() = place?.program?.file?.lowercase() in Where.BROWSERS

    /** The character [key] types in the program in front; null where it types none (an arrow, a shortcut, an accent alone). */
    private fun character(key: Int, scanCode: UInt): Char? {
        val control = down(VK_CONTROL)
        val alt = down(VK_MENU)
        if (control != alt || down(VK_LWIN) || down(VK_RWIN)) return null
        keyStates[VK_SHIFT] = pressedState(down(VK_SHIFT))
        keyStates[VK_CONTROL] = pressedState(control)
        keyStates[VK_MENU] = pressedState(alt)
        val layout = GetKeyboardLayout(GetWindowThreadProcessId(GetForegroundWindow(), null))
        // Windows 10's flag 4: the keyboard's own state stays, so an accent the person has begun is not lost.
        val count = ToUnicodeEx(key.toUInt(), scanCode, keyStates, characters, 8, 4u, layout)
        val char = characters[0].toInt().toChar()
        return if (count == 1 && char >= ' ') char else null
    }

    private fun pressedState(down: Boolean): UByte = if (down) 0x80u else 0u

    /** Tells the picker what changed since it was last told. */
    private fun publish(at: Long) {
        val now = if (works == true) session.suggestions else null
        if (now !== published) {
            if (published == null) pointerAtOpening = pointer()
            published = now
            if (now == null) {
                if (menuOpen) closeMenu()
                onMain { app.hide() }
            } else {
                onMain { app.show(now, at) }
            }
        }
        settle()
    }

    private fun complete(completion: Completion?) {
        // Where emoshi does not work, or it is not known yet whether it does, what was typed stays.
        if (works != true || completion != null && isFullScreen(GetForegroundWindow())) return cancel(micros())
        publish(micros())
        if (completion != null) onMain { app.complete(completion) }
    }

    private fun restores() = works == true && session.restorable && !withModifier()

    /** Follows the mouse and hooks the keyboard for as long as there is a use for them. */
    private fun settle() {
        val mouse = session.active || session.restorable || pickerOpen || menuOpen
        if (mouse != followingMouse) {
            followingMouse = mouse
            follow(MOUSE, mouse)
        }
        val keys = published != null || works == true && session.restorable || pickerOpen || menuOpen || asking != null ||
            settings.takesWinPeriod && !paused || heldCount > 0
        if (keys && hook == null) {
            unheard = 0
            hook = SetWindowsHookExW(WH_KEYBOARD_LL, staticCFunction(::hookedKey), GetModuleHandleW(null), 0u)
        } else if (!keys && !answering) {
            hook?.let(::UnhookWindowsHookEx)
            hook = null
        }
    }

    private fun togglePicker() {
        if (pickerOpen) return closePicker()
        if (isFullScreen(GetForegroundWindow())) return
        if (menuOpen) closeMenu()
        cancel(micros())
        pickerOpen = true
        settle()
        val at = micros()
        onMain { app.openPicker(at) }
    }

    private fun closePicker() {
        pickerOpen = false
        settle()
        onMain { app.hidePicker() }
    }

    private fun closeMenu() {
        menuOpen = false
        settle()
        onMain { app.closeMenu() }
    }

    /** A key on its way to the program in front; whether emoshi takes it. */
    fun hooked(key: KBDLLHOOKSTRUCT): Boolean {
        val start = micros()
        answering = true
        unheard = 0
        val takes = answer(key)
        answering = false
        report.keys.record(micros() - start)
        return takes
    }

    private fun answer(key: KBDLLHOOKSTRUCT): Boolean {
        val flags = key.flags.toInt()
        if (flags and LLKHF_INJECTED != 0 && key.dwExtraInfo == OWN_KEYS) return false
        val code = key.vkCode.toInt()
        if (code !in held.indices) return false
        if (flags and LLKHF_UP != 0) {
            if (!held[code]) return false
            letGo(code)
            if (heldCount == 0) post(SETTLE)
            return true
        }
        if (code in MODIFIERS) return false
        val takes = when {
            asking != null -> asked(code)
            menuOpen && code == VK_ESCAPE -> true.also { closeMenuSoon() }
            settings.takesWinPeriod && !paused && code == VK_OEM_PERIOD && onlyWin() && !isFullScreen(GetForegroundWindow()) -> {
                if (!isHeld(code)) {
                    pressNothing()
                    PostMessageW(window, WM_HOTKEY.toUInt(), 0u, 0)
                }
                true
            }
            pickerOpen -> pickerKey(code, key.scanCode)
            // Closed by the key still held: its repeats are not the program's.
            isHeld(code) && published == null -> true
            published != null -> takes(code) && true.also { suggestionsKey(code) }
            code == VK_BACK && restores() -> true.also { restore() }
            else -> false
        }
        if (takes) {
            if (!held[code]) heldCount++
            held[code] = true
            heldAt[code] = micros()
        }
        if (menuOpen && code != VK_ESCAPE) closeMenuSoon()
        return takes
    }

    /**
     * Whether [key] was taken and is still held. Windows may keep a release to itself (as the screen locks): a key not
     * heard of for longer than any repeats take to start is a new press.
     */
    private fun isHeld(key: Int): Boolean {
        if (held[key] && micros() - heldAt[key] > LONGEST_REPEAT) letGo(key)
        return held[key]
    }

    private fun letGo(key: Int) {
        held[key] = false
        heldCount--
    }

    private fun closeMenuSoon() {
        menuOpen = false
        post(SETTLE)
        onMain { app.closeMenu() }
    }

    private fun suggestionsKey(code: Int) {
        when (code) {
            VK_UP -> session.move(-1)
            VK_DOWN -> session.move(1)
            VK_ESCAPE -> session.close()
            else -> return complete(session.accept())
        }
        publish(micros())
    }

    private fun restore() {
        val typed = session.restore() ?: return
        publish(micros())
        onMain { insert(typed) }
    }

    /** A key for the full picker; whether it takes it. */
    private fun pickerKey(code: Int, scanCode: UInt): Boolean {
        val picked = when (code) {
            VK_UP -> PickerKey.Up
            VK_DOWN -> PickerKey.Down
            VK_LEFT -> PickerKey.Left
            VK_RIGHT -> PickerKey.Right
            VK_PRIOR -> PickerKey.PageUp
            VK_NEXT -> PickerKey.PageDown
            VK_TAB -> if (down(VK_SHIFT)) PickerKey.PreviousTab else PickerKey.NextTab
            VK_RETURN -> PickerKey.Enter
            VK_BACK -> PickerKey.Erase
            VK_ESCAPE -> PickerKey.Escape
            else -> null
        }
        val control = down(VK_CONTROL)
        val alt = down(VK_MENU)
        if (control != alt || onlyWin() || control && picked != null) {
            // The picker's own keys close it as they come to Windows; any other shortcut is the program's.
            if (code != hotkey?.key) {
                pickerOpen = false
                post(SETTLE)
                onMain { app.hidePicker() }
            }
            return false
        }
        if (picked != null) {
            onMain { app.press(picked) }
            return true
        }
        val char = character(code, scanCode) ?: return false
        onMain { app.typeInPicker(char) }
        return true
    }

    /** A key pressed while the preferences ask which keys open the picker. */
    private fun asked(code: Int): Boolean {
        val answer = asking ?: return false
        val modifiers = (if (down(VK_CONTROL)) MOD_CONTROL else 0) or (if (down(VK_MENU)) MOD_ALT else 0) or
            (if (down(VK_SHIFT)) MOD_SHIFT else 0) or (if (down(VK_LWIN) || down(VK_RWIN)) MOD_WIN else 0)
        val keys = KeyCombination(modifiers, code)
        val escape = code == VK_ESCAPE && modifiers == 0
        if (!escape && !keys.usable) return true
        if (modifiers and MOD_WIN != 0) pressNothing()
        asking = null
        onMain { answer(if (escape) null else keys.toString()) }
        return true
    }

    /** Whether the suggestions take [key]. */
    private fun takes(key: Int) = when (key) {
        VK_UP, VK_DOWN, VK_RETURN, VK_TAB, VK_ESCAPE -> !withModifier()
        else -> false
    }

    private fun withModifier() = down(VK_CONTROL) || down(VK_MENU) || down(VK_SHIFT) || down(VK_LWIN) || down(VK_RWIN)

    private fun onlyWin() = (down(VK_LWIN) || down(VK_RWIN)) && !down(VK_CONTROL) && !down(VK_MENU) && !down(VK_SHIFT)

    private fun down(key: Int) = GetAsyncKeyState(key).toInt() and 0x8000 != 0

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

    private val MODIFIERS = setOf(
        VK_SHIFT, VK_CONTROL, VK_MENU, VK_CAPITAL, VK_LSHIFT, VK_RSHIFT, VK_LCONTROL, VK_RCONTROL, VK_LMENU, VK_RMENU, VK_LWIN, VK_RWIN,
    )

    private const val CLASS_NAME = "emoshi.keys"
    private const val KEYBOARD = 6
    private const val MOUSE = 2
    private const val PICKER_KEYS = 1

    /** In microseconds: Windows' slowest start of repeats is a second. */
    private const val LONGEST_REPEAT = 1_500_000L

    /** In microseconds. */
    private const val LONG_REST = 300_000_000L

    /** In microseconds, after which a menu just opened has seen the last of the click that opened it. */
    private const val MENU_SETTLES = 500_000L

    /** A key may come here before the hook hears of it, but not several. */
    private const val MOST_UNHEARD = 4

    // WM_WTSSESSION_CHANGE, and its WTS_CONSOLE_CONNECT, WTS_REMOTE_CONNECT and WTS_SESSION_UNLOCK.
    private const val SESSION_CHANGED = 0x02B1
    private val SESSION_RETURNS = setOf(1, 3, 8)

    /** Sent as part of another key's sequence. */
    private const val NO_KEY = 0xFF
    private const val MOUSE_PRESSES = RI_MOUSE_LEFT_BUTTON_DOWN or RI_MOUSE_RIGHT_BUTTON_DOWN or RI_MOUSE_MIDDLE_BUTTON_DOWN
    private const val SELECT = WM_APP + 1
    private const val PICK = WM_APP + 2
    private const val SETTLE = WM_APP + 3
    private const val TRAY = WM_APP + 4
    private const val CHOSEN = WM_APP + 5
    private const val PICKER_CLOSED = WM_APP + 6
    private const val MENU_OPENED = WM_APP + 7
    private const val CONFIGURE = WM_APP + 8
    private const val PLACE = WM_APP + 9
    private const val ASK_KEYS = WM_APP + 10
    private const val PAUSE = WM_APP + 11
    private const val QUIT = WM_APP + 12
    private const val TYPE = WM_APP + 13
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
