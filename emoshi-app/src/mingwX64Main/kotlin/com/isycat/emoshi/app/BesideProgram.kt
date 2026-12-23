@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKStringFromUtf16
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.wcstr
import platform.posix.SEEK_END
import platform.posix._wfopen
import platform.posix.fclose
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.rewind
import platform.windows.GetModuleFileNameW

internal actual fun readBesideProgram(name: String): ByteArray? {
    val program = memScoped {
        val path = allocArray<UShortVar>(LONGEST_PATH)
        if (GetModuleFileNameW(null, path, LONGEST_PATH.toUInt()) == 0u) return null
        path.toKStringFromUtf16()
    }
    val path = program.substringBeforeLast('\\') + "\\" + name
    val file = _wfopen(path.wcstr, "rb".wcstr) ?: return null
    try {
        fseek(file, 0, SEEK_END)
        val bytes = ByteArray(ftell(file).toInt())
        rewind(file)
        val read = if (bytes.isEmpty()) 0uL else bytes.usePinned { fread(it.addressOf(0), 1u, bytes.size.toULong(), file) }
        return if (read == bytes.size.toULong()) bytes else null
    } finally {
        fclose(file)
    }
}

private const val LONGEST_PATH = 32_768
