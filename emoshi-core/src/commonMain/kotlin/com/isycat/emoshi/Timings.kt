package com.isycat.emoshi

/** Durations in microseconds, counted by size: recording one allocates nothing. */
class Timings(val name: String) {
    // 10 us steps to 10 ms, then all longer ones together.
    private val counts = IntArray(1_001)
    var count = 0
        private set
    var worst = 0L
        private set

    fun record(micros: Long) {
        counts[(micros / 10).coerceIn(0, 1_000).toInt()]++
        count++
        if (micros > worst) worst = micros
    }

    /** The time [share] of the durations are no longer than, to 10 us; the worst where that is past 10 ms. */
    fun within(share: Double): Long {
        var left = kotlin.math.ceil(count * share).toInt()
        for (step in 0 until 1_000) {
            left -= counts[step]
            if (left <= 0) return minOf((step + 1) * 10L, worst)
        }
        return worst
    }

    override fun toString() =
        if (count == 0) "$name: none yet"
        else "$name: $count, half within ${ms(within(.5))}, 99.9% within ${ms(within(.999))}, worst ${ms(worst)}"

    private fun ms(micros: Long) = "${micros / 1_000}.${(micros % 1_000 / 10).toString().padStart(2, '0')} ms"
}
