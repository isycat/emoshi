@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import com.isycat.emoshi.Timings
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.windows.FILETIME
import platform.windows.GetCurrentProcess
import platform.windows.GetProcessTimes
import windowsextra.kept_in_memory
import windowsextra.private_bytes

/** How emoshi keeps to its limits, written to ~/.emoshi/timings.txt as it quits. It holds times alone, no text. */
internal class Report {
    val typing = Timings("Following a key typed")
    val keys = Timings("Holding a key back while the picker is open")
    val showing = Timings("Key typed to picker shown")

    val opening = Timings("Key pressed to full picker shown")

    /** How often emoshi made itself ready again after a rest. */
    var rests = 0

    private val startedAt = micros()

    override fun toString(): String {
        val seconds = (micros() - startedAt) / 1_000_000
        return listOf(
            typing,
            keys,
            showing,
            opening,
            "Put in whole: ${Insertions.whole}, typed: ${Insertions.typed}",
            "Private memory: ${private_bytes() / 1_048_576uL} MB",
            "Kept in memory by Windows: ${kept_in_memory() / 1_048_576uL} MB",
            "Made ready again after a rest: $rests",
            "Processor time: ${cpuMicros() / 1_000} ms in $seconds s",
        ).joinToString("\r\n", postfix = "\r\n")
    }

    private fun cpuMicros(): Long = memScoped {
        val created = alloc<FILETIME>()
        val exited = alloc<FILETIME>()
        val kernel = alloc<FILETIME>()
        val user = alloc<FILETIME>()
        GetProcessTimes(GetCurrentProcess(), created.ptr, exited.ptr, kernel.ptr, user.ptr)
        // In 100 ns.
        (ticks(kernel) + ticks(user)) / 10
    }

    private fun ticks(time: FILETIME) = (time.dwHighDateTime.toLong() shl 32) or time.dwLowDateTime.toLong()
}
