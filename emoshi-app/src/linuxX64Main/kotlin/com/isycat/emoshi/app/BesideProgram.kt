@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.SEEK_END
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.readlink
import platform.posix.rewind

internal actual fun readBesideProgram(name: String): ByteArray? {
    val program = memScoped {
        val path = allocArray<ByteVar>(LONGEST_PATH + 1)
        if (readlink("/proc/self/exe", path, LONGEST_PATH.toULong()) < 0) return null
        path.toKString()
    }
    val file = fopen(program.substringBeforeLast('/') + "/" + name, "rb") ?: return null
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

private const val LONGEST_PATH = 4096
