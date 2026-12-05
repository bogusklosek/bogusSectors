package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.ActiveSector
import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.atomic.AtomicLong

class EvictInactiveSectorsUseCaseTest {
    private val inactiveTimeout = Duration.ofSeconds(5)
    private val clock = AtomicLong(0L)
    private val spawn = sectorOf("spawn")
    private val stats = SectorStats(onlinePlayers = 3, mspt = 20.0)
    private val sectors = FakeSectorRepository()
    private val registerSector = RegisterSectorUseCase(sectors = sectors)
    private val recordHeartbeat = RecordSectorHeartbeatUseCase(sectors = sectors, nanoTime = clock::get)
    private val listActive = ListActiveSectorsUseCase(sectors = sectors)
    private val evictInactive = EvictInactiveSectorsUseCase(
        sectors = sectors,
        inactiveTimeout = inactiveTimeout,
        nanoTime = clock::get,
    )

    @Test
    fun `the inactive timeout must be positive`() {
        assertThatThrownBy { EvictInactiveSectorsUseCase(sectors = sectors, inactiveTimeout = Duration.ZERO) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `an evicted sector is returned once and stays registered`() {
        val gateway = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = gateway)
        recordHeartbeat(gateway = gateway, stats = stats)
        clock.set(inactiveTimeout.toNanos() + 1)

        assertThat(evictInactive()).containsExactly(spawn)
        assertThat(listActive()).isEmpty()
        assertThat(sectors.findByGateway(gateway)).isNotNull()
        assertThat(evictInactive()).isEmpty()
    }

    @Test
    fun `a heartbeat after an eviction makes the sector active again`() {
        val gateway = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = gateway)
        recordHeartbeat(gateway = gateway, stats = stats)
        clock.set(inactiveTimeout.toNanos() + 1)
        evictInactive()

        recordHeartbeat(gateway = gateway, stats = stats)

        assertThat(listActive()).containsExactly(ActiveSector(descriptor = spawn, stats = stats))
    }

    @Test
    fun `a last heartbeat exactly one timeout old is not evicted`() {
        val gateway = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = gateway)
        recordHeartbeat(gateway = gateway, stats = stats)

        clock.set(inactiveTimeout.toNanos())
        assertThat(evictInactive()).isEmpty()

        clock.set(inactiveTimeout.toNanos() + 1)
        assertThat(evictInactive()).containsExactly(spawn)
    }

    @Test
    fun `a sector that never sent a heartbeat is not evicted`() {
        registerSector(descriptor = spawn, gateway = FakeGateway(serial = 1))
        clock.set(inactiveTimeout.toNanos() * 10)

        assertThat(evictInactive()).isEmpty()
    }

    @Test
    fun `a heartbeat that lands during the sweep wins over the eviction`() {
        val gateway = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = gateway)
        recordHeartbeat(gateway = gateway, stats = stats)
        clock.set(inactiveTimeout.toNanos() + 1)
        val heartbeatWhileReading = object : SectorRepository by sectors {
            override fun findAll(): List<RegisteredSector> =
                sectors.findAll().also { recordHeartbeat(gateway = gateway, stats = stats) }
        }

        val sweep = EvictInactiveSectorsUseCase(
            sectors = heartbeatWhileReading,
            inactiveTimeout = inactiveTimeout,
            nanoTime = clock::get,
        )

        assertThat(sweep()).isEmpty()
        assertThat(listActive()).containsExactly(ActiveSector(descriptor = spawn, stats = stats))
    }
}
