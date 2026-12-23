package com.isycat.emoshi

import kotlin.test.Test
import kotlin.test.assertEquals

class TimingsTest {
    @Test
    fun countsBySize() {
        val timings = Timings("Keys")
        assertEquals("Keys: none yet", timings.toString())
        repeat(999) { timings.record(45) }
        timings.record(25_000)
        assertEquals(50, timings.within(.5))
        assertEquals(50, timings.within(.999))
        assertEquals(25_000, timings.within(1.0))
        assertEquals("Keys: 1000, half within 0.05 ms, 99.9% within 0.05 ms, worst 25.00 ms", timings.toString())
    }
}
