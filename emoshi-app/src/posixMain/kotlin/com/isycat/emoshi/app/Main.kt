package com.isycat.emoshi.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs emoshi, or given the name of one of its parts shows that alone ([preview]). */
fun main(args: Array<String>) {
    runUnderOwnName(args)
    val updates = OwnUpdates()
    updates.start()
    if (args.isNotEmpty()) return preview(args)
    runDesktop { desktop -> Resident(desktop, updates) }
    updates.ended()
}

/** Has the updater find the file that people start, where the system hides which it is. */
internal expect fun runUnderOwnName(args: Array<String>)

/** Runs [work] on the main thread, which owns emoshi's windows, after what it does now. */
internal fun onMain(work: () -> Unit) {
    CoroutineScope(mainThread).launch { work() }
}
