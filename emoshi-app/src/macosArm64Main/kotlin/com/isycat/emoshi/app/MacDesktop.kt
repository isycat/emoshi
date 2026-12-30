@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.isycat.emoshi.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.window.Window
import com.isycat.emoshi.picker.MenuItem
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import platform.AppKit.NSApplication
import platform.AppKit.NSApplicationActivationPolicy
import platform.AppKit.NSApplicationDelegateProtocol
import platform.AppKit.NSBezierPath
import platform.AppKit.NSColor
import platform.AppKit.NSEvent
import platform.AppKit.NSEventTypeApplicationDefined
import platform.AppKit.NSImage
import platform.AppKit.NSLineCapStyleRound
import platform.AppKit.NSMenu
import platform.AppKit.NSMenuDelegateProtocol
import platform.AppKit.NSMenuItem
import platform.AppKit.NSSquareStatusItemLength
import platform.AppKit.NSStatusBar
import platform.AppKit.NSStatusItem
import platform.AppKit.NSWindow
import platform.AppKit.NSWindowDelegateProtocol
import platform.AppKit.postEvent
import platform.Foundation.NSBundle
import platform.Foundation.NSMakePoint
import platform.Foundation.NSMakeRect
import platform.Foundation.NSMakeSize
import platform.Foundation.NSNotification
import platform.Foundation.NSSelectorFromString
import platform.darwin.NSObject
import toolkit.files.userHome

/** The updater asks the bundle, which macOS does not hide. */
internal actual fun runUnderOwnName(args: Array<String>) = Unit

internal actual fun runDesktop(make: (Desktop) -> Resident) {
    val application = NSApplication.sharedApplication()
    // In the menu bar, and not in the Dock.
    application.setActivationPolicy(NSApplicationActivationPolicy.NSApplicationActivationPolicyAccessory)
    // The application keeps neither its delegate nor what that holds: this function does, until it ends.
    val desktop = MacDesktop(application)
    desktop.app = make(desktop)
    application.delegate = desktop.delegate
    application.run()
}

private class MacDesktop(private val application: NSApplication) : Desktop {
    lateinit var app: Resident
    val delegate = Delegate(this)

    /** emoshi's window, made once and hidden while closed: Compose's own lets go of nothing as it is closed. */
    private var window: NSWindow? = null
    private var shown by mutableStateOf<@Composable () -> Unit>({})

    override val startLabel get() = "Start at login"
    override val hasTray get() = true

    override fun open(size: DpSize, content: @Composable () -> Unit) {
        shown = content
        if (window == null) {
            Window("emoshi", size) {
                if (this@MacDesktop.window == null) this@MacDesktop.window = window
                shown()
            }
        }
        window?.run {
            setReleasedWhenClosed(false)
            setDelegate(this@MacDesktop.delegate)
            if (!isVisible()) {
                setContentSize(NSMakeSize(size.width.value.toDouble(), size.height.value.toDouble()))
                center()
            }
            makeKeyAndOrderFront(null)
        }
        application.activateIgnoringOtherApps(true)
    }

    override fun closeWindow() {
        window?.orderOut(null)
        // After the press that asks for it, which what is shown still handles.
        onMain { if (window?.isVisible() == false) shown = {} }
    }

    // The menu is made as it opens.
    override fun menuChanged() = Unit

    // The run returns once it has handled an event, for which one is posted: `terminate` would end the process before the restart.
    override fun end() {
        application.stop(null)
        application.postEvent(wakingEvent(), atStart = true)
    }

    /**
     * By a launch agent of the person's own, which macOS reads as they sign in. It names the program as it is now: started
     * from elsewhere, emoshi writes it anew.
     */
    override fun startAtLogin(on: Boolean) {
        val program = NSBundle.mainBundle.executablePath ?: return
        // A download that was not moved runs from a place of the moment, which is gone by the next start.
        if ("/AppTranslocation/" in program) return
        val name = program.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val agent = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
    <key>Label</key><string>com.isycat.emoshi</string>
    <key>ProgramArguments</key><array><string>$name</string></array>
    <key>RunAtLoad</key><true/>
    <key>ProcessType</key><string>Interactive</string>
</dict></plist>
"""
        writeFile(userHome()?.resolve("Library/LaunchAgents/com.isycat.emoshi.plist") ?: return, agent.takeIf { on })
    }
}

private fun wakingEvent(): NSEvent = NSEvent.otherEventWithType(
    NSEventTypeApplicationDefined, location = NSMakePoint(0.0, 0.0), modifierFlags = 0u, timestamp = 0.0, windowNumber = 0, context = null,
    subtype = 0, data1 = 0, data2 = 0,
)!!

/** What macOS tells emoshi, and its menu in the menu bar. */
private class Delegate(private val desktop: MacDesktop) :
    NSObject(), NSApplicationDelegateProtocol, NSMenuDelegateProtocol, NSWindowDelegateProtocol {
    private var statusItem: NSStatusItem? = null
    private var items = emptyList<MenuItem>()

    override fun applicationDidFinishLaunching(notification: NSNotification) {
        val item = NSStatusBar.systemStatusBar.statusItemWithLength(NSSquareStatusItemLength)
        item.button?.image = menuBarMark()
        item.button?.toolTip = "emoshi"
        item.menu = NSMenu().also { it.delegate = this }
        statusItem = item
        desktop.app.started()
    }

    /** emoshi opened again while it runs. */
    override fun applicationShouldHandleReopen(sender: NSApplication, hasVisibleWindows: Boolean): Boolean {
        desktop.app.openPreferences()
        return false
    }

    override fun windowShouldClose(sender: NSWindow): Boolean {
        desktop.closeWindow()
        return false
    }

    override fun menuNeedsUpdate(menu: NSMenu) {
        menu.removeAllItems()
        menu.setAutoenablesItems(false)
        items = desktop.app.menu()
        for ((at, item) in items.withIndex()) {
            val row = NSMenuItem(item.label, if (item.onChoose == null) null else NSSelectorFromString("choose:"), "")
            row.enabled = item.onChoose != null
            row.target = this
            row.setTag(at.toLong())
            menu.addItem(row)
        }
    }

    @ObjCAction
    fun choose(sender: NSMenuItem) {
        items.getOrNull(sender.tag.toInt())?.onChoose?.invoke()
    }
}

/** emoshi's mark without its tile, as a template, which the menu bar colours: the shapes of [Mark], whose grid is 32 from the top. */
private fun menuBarMark(): NSImage {
    val side = 18.0
    val scale = side / 24
    // The mark's inside starts 4 in from its tile's edges.
    fun x(at: Double) = (at - 4) * scale
    fun y(at: Double) = side - (at - 4) * scale
    val image = NSImage(NSMakeSize(side, side))
    image.lockFocus()
    NSColor.blackColor.set()
    for (at in listOf(11.5, 20.5)) {
        val radius = 2.8 * scale
        NSBezierPath.bezierPathWithOvalInRect(NSMakeRect(x(10.0) - radius, y(at) - radius, 2 * radius, 2 * radius)).fill()
    }
    NSBezierPath().run {
        moveToPoint(NSMakePoint(x(18.0), y(7.5)))
        curveToPoint(NSMakePoint(x(18.0), y(24.5)), NSMakePoint(x(23.3), y(12.3)), NSMakePoint(x(23.3), y(19.7)))
        setLineWidth(4 * scale)
        setLineCapStyle(NSLineCapStyleRound)
        stroke()
    }
    image.unlockFocus()
    image.setTemplate(true)
    return image
}
