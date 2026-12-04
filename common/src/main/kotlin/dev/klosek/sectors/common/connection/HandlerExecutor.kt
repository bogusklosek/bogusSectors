package dev.klosek.sectors.common.connection

import io.netty.util.concurrent.DefaultThreadFactory
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.ThreadPoolExecutor.AbortPolicy
import java.util.concurrent.TimeUnit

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
}
