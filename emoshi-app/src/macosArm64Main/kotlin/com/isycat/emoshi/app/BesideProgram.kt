@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

/** Among the app's resources, which for a program outside an app are the files beside it. */
internal actual fun readBesideProgram(name: String): ByteArray? {
    val data = NSData.dataWithContentsOfFile("${NSBundle.mainBundle.resourcePath}/$name") ?: return null
    val bytes = ByteArray(data.length.toInt())
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    return bytes
}
