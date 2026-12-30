package com.isycat.emoshi.app

import kotlin.experimental.ExperimentalNativeApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import platform.windows.COINIT_APARTMENTTHREADED
import platform.windows.CoInitializeEx
import platform.windows.CreateMutexW
import platform.windows.ERROR_ALREADY_EXISTS
import platform.windows.GetLastError
import windowsextra.keep_in_memory
import windowsextra.run_promptly

/** What the launcher in emoshi.exe calls, which runs emoshi as a library in its own process (toolkit-updates' docs/updates.md). */
@Suppress("unused", "UNUSED_PARAMETER")
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("toolkit_program_main")
fun programMain(count: Int, arguments: CPointer<CPointerVar<ByteVar>>?): Int {
    main()
    return 0
}

@OptIn(ExperimentalForeignApi::class)
fun main() {
    val updates = OwnUpdates()
    updates.start()
    // One emoshi a session: a second would offer every emoji twice. The mutex lasts as long as the process.
    CreateMutexW(null, 0, "Local\\com.isycat.emoshi")
    if (GetLastError() == ERROR_ALREADY_EXISTS.toUInt()) return
    run_promptly()
    // The caret as programs tell screen readers comes over COM.
    CoInitializeEx(null, COINIT_APARTMENTTHREADED)
    MainLoop.prepare()
    val report = Report()
    val emoshi = Emoshi(report, updates)
    KeyThread.start(emoshi, report)
    emoshi.rehearse {
        keep_in_memory(MOST_KEPT)
        if (!emoshi.settings.isSetUp) emoshi.openPreferences()
    }
    MainLoop.run()
    updates.ended()
}

/** Of the computer's memory, in bytes: what emoshi takes at rest, with some room. */
private const val MOST_KEPT = 67_108_864uL
