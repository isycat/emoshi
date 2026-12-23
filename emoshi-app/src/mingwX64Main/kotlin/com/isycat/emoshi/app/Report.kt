@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import com.isycat.emoshi.Timings
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKStringFromUtf16
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.wcstr
import platform.posix._wfopen
import platform.posix.fclose
import platform.posix.fwrite
import platform.windows.CreateDirectoryW
import platform.windows.FILETIME
import platform.windows.GetCurrentProcess
import platform.windows.GetEnvironmentVariableW
import platform.windows.GetProcessTimes
import platform.windows.SW_SHOWNORMAL
import platform.windows.ShellExecuteW
import windowsextra.private_bytes

/** How emoshi keeps to its limits, written to ~/.emoshi/timings.txt when asked for. It holds times alone, no text. */
internal class Report {
    val typing = Timings("Following a key typed")
    val keys = Timings("Holding a key back while the picker is open")
    val showing = Timings("Key typed to picker shown")

    private var lastAt = micros()
    private var lastCpu = cpuMicros()

    /** Writes the figures so far and opens them. */
    fun open() {
        val home = environment("USERPROFILE") ?: return
        val directory = "$home\\.emoshi"
        CreateDirectoryW(directory, null)
        val file = "$directory\\timings.txt"
        write(file, text())
        ShellExecuteW(null, "open", file, null, null, SW_SHOWNORMAL)
    }

    private fun text(): String {
        val at = micros()
        val cpu = cpuMicros()
        val seconds = (at - lastAt) / 1_000_000
        val cpuMillis = (cpu - lastCpu) / 1_000
        lastAt = at
        lastCpu = cpu
        return listOf(
            typing,
            keys,
            showing,
            "Private memory: ${private_bytes() / 1_048_576uL} MB",
            "Processor time since the last report: $cpuMillis ms in $seconds s",
        ).joinToString("\r\n", postfix = "\r\n")
    }

    private fun write(path: String, text: String) = memScoped {
        val file = _wfopen(path.wcstr.ptr, "wb".wcstr.ptr) ?: return@memScoped
        val bytes = text.encodeToByteArray()
        bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong(), file) }
        fclose(file)
    }

    private fun environment(name: String): String? = memScoped {
        val value = allocArray<UShortVar>(LONGEST_PATH)
        val length = GetEnvironmentVariableW(name, value, LONGEST_PATH.toUInt()).toInt()
        if (length in 1 until LONGEST_PATH) value.toKStringFromUtf16() else null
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

    private companion object {
        const val LONGEST_PATH = 1_024
    }
}
