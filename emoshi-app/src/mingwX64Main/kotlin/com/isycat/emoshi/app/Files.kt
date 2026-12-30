@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import androidx.compose.ui.graphics.Color
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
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
import toolkit.files.programDirectory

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

internal actual fun readOwnFile(name: String): String? = ownFile(name)?.let(::readFile)?.decodeToString()

internal actual fun writeOwnFile(name: String, text: String) {
    val path = ownFile(name) ?: return
    val file = _wfopen("$path.new".wcstr, "wb".wcstr) ?: return
    val bytes = text.encodeToByteArray()
    val written = if (bytes.isEmpty()) 0uL else bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong(), file) }
    if (fclose(file) == 0 && written == bytes.size.toULong()) MoveFileExW("$path.new", path, MOVEFILE_REPLACE_EXISTING.toUInt())
}

/** The path of emoshi's program, the one file that people start. */
internal fun ownProgram(): String? = memScoped {
    val path = allocArray<UShortVar>(LONGEST_PATH)
    if (GetModuleFileNameW(null, path, LONGEST_PATH.toUInt()) == 0u) null else path.toKStringFromUtf16()
}

/** In the directory of emoshi's library, where that one file unpacked itself. */
internal actual fun readBesideProgram(name: String): ByteArray? = programDirectory()?.let { readFile("$it/$name") }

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

/** Windows' colours for programs, as the person has them now. */
internal fun systemTheme(): Theme {
    val dark = personalization("AppsUseLightTheme") == 0
    return Theme(dark, accent(if (dark) LIGHTER_ACCENT else DARKER_ACCENT))
}

/** One of the shades of the person's accent colour, which Windows keeps from the lightest to the darkest. */
private fun accent(shade: Int): Color? = memScoped {
    val palette = allocArray<UByteVar>(SHADES * 4)
    val size = alloc<UIntVar>()
    size.value = (SHADES * 4).toUInt()
    val key = "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Accent"
    val read = RegGetValueW(HKEY_CURRENT_USER, key, "AccentPalette", RRF_RT_REG_BINARY, null, palette, size.ptr)
    if (read != ERROR_SUCCESS || size.value < (shade * 4 + 3).toUInt()) return@memScoped null
    Color(palette[shade * 4].toInt(), palette[shade * 4 + 1].toInt(), palette[shade * 4 + 2].toInt())
}

private const val SHADES = 8
private const val RRF_RT_REG_BINARY = 8u

// WinUI's AccentFillColorDefault: SystemAccentColorLight2 on dark, SystemAccentColorDark1 on light.
private const val LIGHTER_ACCENT = 1
private const val DARKER_ACCENT = 4

private fun personalization(name: String): Int? = memScoped {
    val value = alloc<UIntVar>()
    val size = alloc<UIntVar>()
    size.value = sizeOf<UIntVar>().toUInt()
    val key = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
    val read = RegGetValueW(HKEY_CURRENT_USER, key, name, RRF_RT_REG_DWORD.toUInt(), null, value.ptr, size.ptr)
    if (read == ERROR_SUCCESS) value.value.toInt() else null
}
