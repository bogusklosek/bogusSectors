package dev.klosek.sectors.common.connection

import java.util.concurrent.ThreadLocalRandom
import kotlin.time.Duration

// Equal jitter: the n-th delay is uniform in [d / 2, d] for d = min(max, min * 2^n).
internal class Backoff(min: Duration, max: Duration) {
    private val minMillis: Long = min.inWholeMilliseconds
    private val maxMillis: Long = max.inWholeMilliseconds
    private var attempts = 0

    init {
        require(minMillis >= 1 && minMillis <= maxMillis) { "backoff needs 1 ms <= min <= max, was $min and $max" }
    }

    fun nextDelayMillis(): Long {
        // min * 2^n <= max exactly when min <= max shr n, so the comparison cannot overflow.
        val ceiling = if (minMillis <= (maxMillis shr attempts)) minMillis shl attempts else maxMillis
        attempts = minOf(a = attempts + 1, b = MAX_ATTEMPTS)
        val half = ceiling / 2
        return half + ThreadLocalRandom.current().nextLong(ceiling - half + 1)
    }

    fun reset() {
        attempts = 0
    }

    private companion object {
        // Shifts stay below 64 bits; from 63 on, max shr n is 0, so the ceiling stays at max.
        const val MAX_ATTEMPTS = 63
    }
}
