package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicLong

class RecordSectorHeartbeatUseCaseTest {
    private val clock = AtomicLong(0L)
    private val spawn = sectorOf("spawn")
    private val stats = SectorStats(onlinePlayers = 3, mspt = 20.0)
    private val sectors = FakeSectorRepository()
    private val registerSector = RegisterSectorUseCase(sectors = sectors)
    private val recordHeartbeat = RecordSectorHeartbeatUseCase(sectors = sectors, nanoTime = clock::get)

    @Test
    fun `heartbeat stores the stats and the time of the call`() {
        val gateway = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = gateway)
        clock.set(42L)

        assertThat(recordHeartbeat(gateway = gateway, stats = stats)).isTrue()

        val stored = sectors.findByGateway(gateway)
        assertThat(stored?.stats).isEqualTo(stats)
        assertThat(stored?.lastHeartbeatNanos).isEqualTo(42L)
    }

    @Test
    fun `a heartbeat from a replaced session returns false and changes nothing`() {
        val old = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = old)
        registerSector(descriptor = spawn, gateway = FakeGateway(serial = 2))

        assertThat(recordHeartbeat(gateway = old, stats = stats)).isFalse()
        assertThat(sectors.findAll().single().stats).isNull()
    }

    @Test
    fun `a heartbeat from a gateway without a sector returns false`() {
        assertThat(recordHeartbeat(gateway = FakeGateway(serial = 1), stats = stats)).isFalse()
    }
}
