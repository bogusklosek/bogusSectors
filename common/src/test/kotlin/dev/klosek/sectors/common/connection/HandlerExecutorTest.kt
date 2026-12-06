package dev.klosek.sectors.common.connection

import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class HandlerExecutorTest {
    @Test
    fun terminationCompletesAfterTheTimeoutEvenWhenATaskIgnoresInterrupts() {
        val executor = HandlerExecutor(threads = 1, queueCapacity = 1, threadNamePrefix = "sectors-test-handler")
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        executor.execute {
            started.countDown()
            // Swallows the interrupt, as a handler stuck in a blocking call may.
            while (release.count > 0) runCatching { release.await() }
        }
        assertTrue(started.await(5, TimeUnit.SECONDS))

        val began = System.nanoTime()
        executor.shutdownWithin(timeoutMillis = 100)
        executor.termination.get(5, TimeUnit.SECONDS)

        assertFalse(executor.isTerminated)
        assertTrue(System.nanoTime() - began < 3.seconds.inWholeNanoseconds)
        release.countDown()
    }
}
