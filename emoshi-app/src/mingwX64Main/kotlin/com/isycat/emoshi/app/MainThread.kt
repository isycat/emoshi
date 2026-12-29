package com.isycat.emoshi.app

import androidx.compose.ui.util.DesktopNativeMainThread
import kotlin.coroutines.CoroutineContext

internal actual val mainThread: CoroutineContext get() = DesktopNativeMainThread.dispatcher
