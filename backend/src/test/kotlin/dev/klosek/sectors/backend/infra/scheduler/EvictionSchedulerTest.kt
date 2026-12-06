package dev.klosek.sectors.backend.infra.scheduler

import dev.klosek.sectors.backend.application.players.usecase.RemoveExpiredTransfersUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.EvictInactiveSectorsUseCase
import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.domain.repository.TransferRepository
import dev.klosek.sectors.backend.infra.persistence.adapter.SectorRepositoryImpl
import dev.klosek.sectors.backend.infra.persistence.adapter.TransferRepositoryImpl
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

class EvictionSchedulerTest {
    private val interval = Duration.ofMillis(10)

    @Test
    fun `both sweeps run repeatedly`() {
        val sectors = CountingSectors()
        val transfers = CountingTransfers()
        scheduler(sectors, transfers).use { scheduler ->
            scheduler.start()

            eventually("three sweeps of each") { sectors.sweeps.get() >= 3 && transfers.sweeps.get() >= 3 }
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
    fun `a failing eviction does not skip the transfer sweep`() {
        val transfers = CountingTransfers()
        scheduler(CountingSectors(failingSweeps = Int.MAX_VALUE), transfers).use { scheduler ->
            scheduler.start()

            eventually("transfer sweeps while evictions fail") { transfers.sweeps.get() >= 3 }
        }
    }

    @Test
    fun `a failing transfer sweep does not skip the eviction`() {
        val sectors = CountingSectors()
        scheduler(sectors, CountingTransfers(failingSweeps = Int.MAX_VALUE)).use { scheduler ->
            scheduler.start()

            eventually("eviction sweeps while transfer sweeps fail") { sectors.sweeps.get() >= 3 }
        }
    }

    @Test
    fun `no sweep runs after close`() {
        val sectors = CountingSectors()
        val transfers = CountingTransfers()
        val scheduler = scheduler(sectors, transfers)
        scheduler.start()
        eventually("the first sweep") { sectors.sweeps.get() >= 1 && transfers.sweeps.get() >= 1 }

        scheduler.close()
        val sweepsAtClose = sectors.sweeps.get()
        val transferSweepsAtClose = transfers.sweeps.get()
        Thread.sleep(100)

        assertThat(sectors.sweeps.get()).isEqualTo(sweepsAtClose)
        assertThat(transfers.sweeps.get()).isEqualTo(transferSweepsAtClose)
    }

    @Test
    fun `a non-positive interval is rejected`() {
        assertThatThrownBy {
            EvictionScheduler(
                evictInactiveSectors = EvictInactiveSectorsUseCase(sectors = CountingSectors(), inactiveTimeout = Duration.ofSeconds(5)),
                removeExpiredTransfers = RemoveExpiredTransfersUseCase(transfers = CountingTransfers(), transferTimeout = Duration.ofSeconds(10)),
                interval = Duration.ZERO,
            )
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun scheduler(sectors: CountingSectors, transfers: CountingTransfers = CountingTransfers()): EvictionScheduler =
        EvictionScheduler(
            evictInactiveSectors = EvictInactiveSectorsUseCase(sectors = sectors, inactiveTimeout = Duration.ofSeconds(5)),
            removeExpiredTransfers = RemoveExpiredTransfersUseCase(transfers = transfers, transferTimeout = Duration.ofSeconds(10)),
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

    private class CountingTransfers(private val failingSweeps: Int = 0) : TransferRepository by TransferRepositoryImpl() {
        val sweeps = AtomicInteger()

        override fun removeExpired(nowNanos: Long, timeout: Duration): Unit {
            val sweep = sweeps.incrementAndGet()
            check(sweep > failingSweeps) { "transfer sweep $sweep fails on purpose" }
        }
    }
}
