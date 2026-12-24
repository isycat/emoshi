package com.isycat.emoshi.app

import kotlinx.cinterop.ExperimentalForeignApi
import platform.windows.COINIT_APARTMENTTHREADED
import platform.windows.CoInitializeEx
import platform.windows.CreateMutexW
import platform.windows.ERROR_ALREADY_EXISTS
import platform.windows.GetLastError
import windowsextra.keep_in_memory
import windowsextra.run_promptly

@OptIn(ExperimentalForeignApi::class)
fun main() {
    // One emoshi a session: a second would offer every emoji twice. The mutex lasts as long as the process.
    CreateMutexW(null, 0, "Local\\com.isycat.emoshi")
    if (GetLastError() == ERROR_ALREADY_EXISTS.toUInt()) return
    run_promptly()
    // The caret as programs tell screen readers comes over COM.
    CoInitializeEx(null, COINIT_APARTMENTTHREADED)
    MainLoop.prepare()
    val report = Report()
    val emoshi = Emoshi(report)
    KeyThread.start(emoshi, report)
    emoshi.rehearse { keep_in_memory(MOST_KEPT) }
    MainLoop.run()
}

/** Of the computer's memory, in bytes: what emoshi takes at rest, with some room. */
private const val MOST_KEPT = 67_108_864uL
