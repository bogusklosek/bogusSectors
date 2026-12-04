package dev.klosek.sectors.backend.infra.scheduler

import dev.klosek.sectors.backend.application.sectors.usecase.EvictInactiveSectorsUseCase
import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.infra.persistence.adapter.SectorRepositoryImpl
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

class EvictionSchedulerTest {
    private val interval = Duration.ofMillis(10)

    @Test
    fun `the eviction runs repeatedly`() {
        val sectors = CountingSectors()
        scheduler(sectors).use { scheduler ->
            scheduler.start()

            eventually("three sweeps") { sectors.sweeps.get() >= 3 }
        }
    }

    @Test
    fun `a failing sweep does not stop the schedule`() {
        val sectors = CountingSectors(failingSweeps = 2)
        scheduler(sectors).use { scheduler ->
            scheduler.start()

            eventually("sweeps after the failures") { sectors.sweeps.get() >= 4 }
        }
    }

    @Test
    fun `no sweep runs after close`() {
        val sectors = CountingSectors()
        val scheduler = scheduler(sectors)
        scheduler.start()
        eventually("the first sweep") { sectors.sweeps.get() >= 1 }

        scheduler.close()
        val sweepsAtClose = sectors.sweeps.get()
        Thread.sleep(100)

        assertThat(sectors.sweeps.get()).isEqualTo(sweepsAtClose)
    }

    @Test
    fun `a non-positive interval is rejected`() {
        assertThatThrownBy {
            EvictionScheduler(
                evictInactiveSectors = EvictInactiveSectorsUseCase(sectors = CountingSectors(), inactiveTimeout = Duration.ofSeconds(5)),
                interval = Duration.ZERO,
            )
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun scheduler(sectors: CountingSectors): EvictionScheduler =
        EvictionScheduler(
            evictInactiveSectors = EvictInactiveSectorsUseCase(sectors = sectors, inactiveTimeout = Duration.ofSeconds(5)),
            interval = interval,
        )

    private fun eventually(what: String, timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(5)
        }
    }

    private class CountingSectors(private val failingSweeps: Int = 0) : SectorRepository by SectorRepositoryImpl() {
        val sweeps = AtomicInteger()

        override fun findAll(): List<RegisteredSector> {
            val sweep = sweeps.incrementAndGet()
            check(sweep > failingSweeps) { "sweep $sweep fails on purpose" }
            return emptyList()
        }
    }
}
