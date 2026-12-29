package com.isycat.emoshi.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.runWindows

internal actual fun showWindow(size: DpSize, content: @Composable (close: () -> Unit) -> Unit) {
    Window("emoshi preview", size) { content { window.close() } }
    runWindows()
}
