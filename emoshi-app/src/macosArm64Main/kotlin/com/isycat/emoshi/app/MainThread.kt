package com.isycat.emoshi.app

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers

internal actual val mainThread: CoroutineContext get() = Dispatchers.Main
