package com.isycat.emoshi

internal actual val programsOff: OffList by lazy {
    val system = System.getProperty("os.name").lowercase()
    when {
        system.startsWith("windows") -> windowsOff
        system.startsWith("mac") -> macOff
        else -> linuxOff
    }
}
