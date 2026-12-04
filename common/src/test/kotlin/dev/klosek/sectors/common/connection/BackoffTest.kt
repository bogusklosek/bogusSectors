package dev.klosek.sectors.common.connection

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class BackoffTest {
    private val min = 100.milliseconds
    private val max = 2.seconds

    @Test
    fun everyDrawIsInTheEqualJitterRangeOfItsStep() {
        for (attempt in 0..10) {
            val ceiling = minOf(a = 2000L, b = 100L shl attempt)
            repeat(1000) {
                val backoff = Backoff(min = min, max = max)
                repeat(attempt) { backoff.nextDelayMillis() }
                val delay = backoff.nextDelayMillis()
                assertTrue(delay in ceiling / 2..ceiling, "attempt $attempt gave $delay, outside [${ceiling / 2}, $ceiling]")
            }
        }
    }

    @Test
    fun delayReachesTheMaximumAndStaysThere() {
        val delays = List(1000) {
            val backoff = Backoff(min = min, max = max)
            repeat(10) { backoff.nextDelayMillis() }
            backoff.nextDelayMillis()
        }
        assertTrue(delays.all { it in 1000L..2000L }, "delays after the maximum: ${delays.filter { it !in 1000L..2000L }}")
        assertTrue(delays.max() > 1500L, "the ceiling never reached the maximum, largest delay ${delays.max()}")
    }

    @Test
    fun resetStartsAgainFromTheMinimum() {
        val backoff = Backoff(min = min, max = max)
        repeat(10) { backoff.nextDelayMillis() }
        val afterReset = List(1000) {
            backoff.reset()
            backoff.nextDelayMillis()
        }
        assertTrue(afterReset.all { it in 50L..100L }, "after reset the delays were ${afterReset.filter { it !in 50L..100L }}")
    }

    @Test
    fun hugeAttemptCountsNeitherOverflowNorReachZero() {
        val bounded = Backoff(min = min, max = max)
        val unbounded = Backoff(min = min, max = Duration.INFINITE)
        repeat(10) { bounded.nextDelayMillis() }
        repeat(100_000) {
            val delay = bounded.nextDelayMillis()
            assertTrue(delay in 1000L..2000L, "bounded delay ${delay} is outside the maximum range")
            assertTrue(unbounded.nextDelayMillis() > 0L, "unbounded delay turned non-positive")
        }
    }
}
