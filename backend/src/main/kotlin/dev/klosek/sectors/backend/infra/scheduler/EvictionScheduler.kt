package dev.klosek.sectors.backend.infra.scheduler

import dev.klosek.sectors.backend.application.players.usecase.RemoveExpiredTransfersUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.EvictInactiveSectorsUseCase
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class EvictionScheduler(
    private val evictInactiveSectors: EvictInactiveSectorsUseCase,
    private val removeExpiredTransfers: RemoveExpiredTransfersUseCase,
    private val interval: Duration,
) : AutoCloseable {
    init {
        require(interval.isPositive) { "eviction interval must be positive, was $interval" }
    }

    private val log = LoggerFactory.getLogger(EvictionScheduler::class.java)
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, THREAD_NAME).apply { isDaemon = true }
    }

    fun start(): Unit {
        val nanos = interval.toNanos()
        executor.scheduleWithFixedDelay(::sweep, nanos, nanos, TimeUnit.NANOSECONDS)
    }

    override fun close() {
        executor.shutdown()
        executor.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    // A Throwable that escapes a scheduled task would cancel every later sweep, so each sweep is logged here.
    private fun sweep(): Unit {
        guarded(name = "eviction") { evictInactiveSectors() }
        guarded(name = "transfer") { removeExpiredTransfers() }
    }

    private fun guarded(name: String, action: () -> Unit): Unit {
        try {
            action()
        } catch (failure: Throwable) {
            log.error("$name sweep failed, the next one runs as scheduled", failure)
        }
    }

    private companion object {
        const val THREAD_NAME = "sectors-eviction"
        const val CLOSE_TIMEOUT_SECONDS = 1L
    }
}
