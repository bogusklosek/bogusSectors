package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.ActiveSector
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ListActiveSectorsUseCaseTest {
    private val spawn = sectorOf("spawn")
    private val stats = SectorStats(onlinePlayers = 3, mspt = 20.0)
    private val sectors = FakeSectorRepository()
    private val registerSector = RegisterSectorUseCase(sectors = sectors)
    private val recordHeartbeat = RecordSectorHeartbeatUseCase(sectors = sectors)
    private val listActive = ListActiveSectorsUseCase(sectors = sectors)

    @Test
    fun `a heartbeat makes a registered sector listed with its stats`() {
        val gateway = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = gateway)

        recordHeartbeat(gateway = gateway, stats = stats)

        assertThat(listActive()).containsExactly(ActiveSector(descriptor = spawn, stats = stats))
    }

    @Test
    fun `a registered sector without a heartbeat is not listed`() {
        registerSector(descriptor = spawn, gateway = FakeGateway(serial = 1))

        assertThat(listActive()).isEmpty()
    }
}
