package com.isycat.emoshi

/** Durations in microseconds, counted by size: recording one allocates nothing. */
class Timings(val name: String) {
    // 10 us steps to 10 ms, then 1 ms steps to 1 s, then all longer ones together.
    private val counts = IntArray(2_000)
    var count = 0
        private set
    var worst = 0L
        private set

    fun record(micros: Long) {
        counts[(if (micros < 10_000) micros / 10 else 990 + micros / 1_000).coerceIn(0, 1_999).toInt()]++
        count++
        if (micros > worst) worst = micros
    }

    /** The time [share] of the durations are no longer than, to 10 us, or to 1 ms past 10 ms. */
    fun within(share: Double): Long {
        var left = kotlin.math.ceil(count * share).toInt()
        for (step in counts.indices) {
            left -= counts[step]
            if (left <= 0) return minOf(if (step < 1_000) (step + 1) * 10L else (step - 989) * 1_000L, worst)
        }
        return worst
    }

    override fun toString() =
        if (count == 0) "$name: none yet"
        else "$name: $count, half within ${ms(within(.5))}, 99.9% within ${ms(within(.999))}, worst ${ms(worst)}"

    private fun ms(micros: Long) = "${micros / 1_000}.${(micros % 1_000 / 10).toString().padStart(2, '0')} ms"
}
