@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKStringFromUtf16
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.cinterop.wcstr
import platform.posix.SEEK_END
import platform.posix._wfopen
import platform.posix.fclose
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.rewind
import platform.windows.CreateDirectoryW
import platform.windows.ERROR_SUCCESS
import platform.windows.GetEnvironmentVariableW
import platform.windows.GetModuleFileNameW
import platform.windows.HKEY_CURRENT_USER
import platform.windows.MOVEFILE_REPLACE_EXISTING
import platform.windows.MoveFileExW
import platform.windows.REG_SZ
import platform.windows.RRF_RT_REG_DWORD
import platform.windows.RegDeleteKeyValueW
import platform.windows.RegGetValueW
import platform.windows.RegSetKeyValueW

private const val LONGEST_PATH = 32_768

/** The file [name] of emoshi's own, in ~/.emoshi; null where the person has no home. */
internal fun ownFile(name: String): String? = memScoped {
    val home = allocArray<UShortVar>(LONGEST_PATH)
    if (GetEnvironmentVariableW("USERPROFILE", home, LONGEST_PATH.toUInt()).toInt() !in 1 until LONGEST_PATH) return@memScoped null
    val directory = home.toKStringFromUtf16() + "\\.emoshi"
    CreateDirectoryW(directory, null)
    "$directory\\$name"
}

internal fun readFile(path: String): ByteArray? {
    val file = _wfopen(path.wcstr, "rb".wcstr) ?: return null
    try {
        fseek(file, 0, SEEK_END)
        val bytes = ByteArray(ftell(file))
        rewind(file)
        val read = if (bytes.isEmpty()) 0uL else bytes.usePinned { fread(it.addressOf(0), 1u, bytes.size.toULong(), file) }
        return if (read == bytes.size.toULong()) bytes else null
    } finally {
        fclose(file)
    }
}

/** Writes [text] to one of emoshi's own files, which holds the old text until all of the new is written. */
internal fun writeOwnFile(name: String, text: String) {
    val path = ownFile(name) ?: return
    val file = _wfopen("$path.new".wcstr, "wb".wcstr) ?: return
    val bytes = text.encodeToByteArray()
    val written = if (bytes.isEmpty()) 0uL else bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong(), file) }
    if (fclose(file) == 0 && written == bytes.size.toULong()) MoveFileExW("$path.new", path, MOVEFILE_REPLACE_EXISTING.toUInt())
}

/** The path of emoshi's program. */
internal fun ownProgram(): String? = memScoped {
    val path = allocArray<UShortVar>(LONGEST_PATH)
    if (GetModuleFileNameW(null, path, LONGEST_PATH.toUInt()) == 0u) null else path.toKStringFromUtf16()
}

internal actual fun readBesideProgram(name: String): ByteArray? =
    ownProgram()?.let { readFile(it.substringBeforeLast('\\') + "\\" + name) }

/** Has Windows start emoshi as the person signs in, or no longer. */
internal fun startWithWindows(on: Boolean) = memScoped {
    if (on) {
        val command = "\"${ownProgram() ?: return@memScoped}\""
        val text = command.wcstr
        RegSetKeyValueW(HKEY_CURRENT_USER, RUN, "emoshi", REG_SZ.toUInt(), text.ptr, ((command.length + 1) * 2).toUInt())
    } else {
        RegDeleteKeyValueW(HKEY_CURRENT_USER, RUN, "emoshi")
    }
}

private const val RUN = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"

/** Whether the person's Windows shows programs dark. */
internal fun systemIsDark(): Boolean = personalization("AppsUseLightTheme") == 0

/** Whether the person lets Windows show what is behind its surfaces. */
internal fun systemIsTransparent(): Boolean = personalization("EnableTransparency") != 0

private fun personalization(name: String): Int? = memScoped {
    val value = alloc<UIntVar>()
    val size = alloc<UIntVar>()
    size.value = sizeOf<UIntVar>().toUInt()
    val key = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
    val read = RegGetValueW(HKEY_CURRENT_USER, key, name, RRF_RT_REG_DWORD.toUInt(), null, value.ptr, size.ptr)
    if (read == ERROR_SUCCESS) value.value.toInt() else null
}
