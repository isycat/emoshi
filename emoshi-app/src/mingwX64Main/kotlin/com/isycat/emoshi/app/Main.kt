package com.isycat.emoshi.app

import androidx.compose.ui.window.runWindows
import kotlinx.cinterop.ExperimentalForeignApi
import platform.windows.COINIT_APARTMENTTHREADED
import platform.windows.CoInitializeEx
import platform.windows.CreateMutexW
import platform.windows.ERROR_ALREADY_EXISTS
import platform.windows.GetLastError

@OptIn(ExperimentalForeignApi::class)
fun main() {
    // One emoshi a session: a second would offer every emoji twice. The mutex lasts as long as the process.
    CreateMutexW(null, 0, "Local\\com.isycat.emoshi")
    if (GetLastError() == ERROR_ALREADY_EXISTS.toUInt()) return
    // The caret as programs tell screen readers comes over COM.
    CoInitializeEx(null, COINIT_APARTMENTTHREADED.toUInt())
    val report = Report()
    val popup = Popup(report)
    popup.open()
    KeyThread.start(popup, report)
    runWindows()
}
