package com.isycat.emoshi.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.window.Window
import platform.AppKit.NSApplication
import platform.AppKit.NSApplicationActivationPolicy
import platform.AppKit.NSApplicationDelegateProtocol
import platform.darwin.NSObject

internal actual fun showWindow(size: DpSize, content: @Composable (close: () -> Unit) -> Unit) {
    val application = NSApplication.sharedApplication()
    // The application does not keep its delegate itself: this function does, until the window is closed.
    val delegate = object : NSObject(), NSApplicationDelegateProtocol {
        override fun applicationShouldTerminateAfterLastWindowClosed(sender: NSApplication) = true
    }
    application.setActivationPolicy(NSApplicationActivationPolicy.NSApplicationActivationPolicyRegular)
    application.delegate = delegate
    Window("emoshi preview", size) { content { window.close() } }
    application.activateIgnoringOtherApps(true)
    application.run()
}
