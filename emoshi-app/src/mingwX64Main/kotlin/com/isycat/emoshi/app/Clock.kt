@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.emoshi.app

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.windows.LARGE_INTEGER
import platform.windows.QueryPerformanceCounter
import platform.windows.QueryPerformanceFrequency

private val ticksPerSecond: Long = memScoped {
    val frequency = alloc<LARGE_INTEGER>()
    QueryPerformanceFrequency(frequency.ptr)
    frequency.QuadPart
}

/** Microseconds on a clock that only goes forward. */
internal fun micros(): Long = memScoped {
    val now = alloc<LARGE_INTEGER>()
    QueryPerformanceCounter(now.ptr)
    now.QuadPart / ticksPerSecond * 1_000_000 + now.QuadPart % ticksPerSecond * 1_000_000 / ticksPerSecond
}
