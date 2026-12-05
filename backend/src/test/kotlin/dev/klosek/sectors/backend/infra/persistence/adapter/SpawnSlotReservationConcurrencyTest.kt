package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.service.SpawnSectorSelector
import dev.klosek.sectors.common.sector.SectorType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val THREAD_COUNT = 8
private const val ATTEMPTS_PER_THREAD = 20

class SpawnSlotReservationConcurrencyTest {
    private val sectors = SectorRepositoryImpl()
    private val selector = SpawnSectorSelector(sectors = sectors)

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    fun `concurrent joins fill every spawn exactly to its maximum`() {
        val spawns = listOf("spawn-a", "spawn-b").mapIndexed { index, id ->
            RegisteredSector(
                descriptor = sectorOf(id).copy(type = SectorType.SPAWN),
                gateway = FakeGateway(serial = index),
                stats = SectorStats(onlinePlayers = 0, mspt = 5.0),
            )
        }
        spawns.forEach { spawn -> sectors.save(spawn) }
        val reserved = AtomicInteger(0)
        val startGate = CountDownLatch(1)
        val workers = List(THREAD_COUNT) {
            thread {
                startGate.await()
                repeat(ATTEMPTS_PER_THREAD) { if (selector.reserveSlot() != null) reserved.incrementAndGet() }
            }
        }
        startGate.countDown()
        workers.forEach { worker -> worker.join() }

        val capacity = spawns.sumOf { spawn -> spawn.descriptor.maxPlayers }
        assertThat(reserved.get()).isEqualTo(capacity)
        sectors.findAll().forEach { spawn -> assertThat(spawn.reservedSlots).isEqualTo(spawn.descriptor.maxPlayers) }
    }
}
