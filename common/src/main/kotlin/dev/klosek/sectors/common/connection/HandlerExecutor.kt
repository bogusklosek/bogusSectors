package dev.klosek.sectors.common.connection

import io.netty.util.concurrent.DefaultThreadFactory
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.ThreadPoolExecutor.AbortPolicy
import java.util.concurrent.TimeUnit

// A handler still running after this long is interrupted, and the close completes even if it ignores the interrupt.
internal const val HANDLER_SHUTDOWN_TIMEOUT_MILLIS = 1_000L

// A full queue rejects the task: requests then get OVERLOADED, messages are dropped.
internal class HandlerExecutor(threads: Int, queueCapacity: Int, threadNamePrefix: String) : ThreadPoolExecutor(
    threads,
    threads,
    0L,
    TimeUnit.MILLISECONDS,
    ArrayBlockingQueue<Runnable>(queueCapacity),
    DefaultThreadFactory(threadNamePrefix, true),
    AbortPolicy(),
) {
    val termination: CompletableFuture<Void> = CompletableFuture()

    override fun terminated() {
        termination.complete(null)
    }

    fun shutdownWithin(timeoutMillis: Long): Unit {
        shutdown()
        CompletableFuture.delayedExecutor(timeoutMillis, TimeUnit.MILLISECONDS).execute {
            shutdownNow()
            // A handler that ignores the interrupt must not hold the close forever.
            termination.complete(null)
        }
    }
}
