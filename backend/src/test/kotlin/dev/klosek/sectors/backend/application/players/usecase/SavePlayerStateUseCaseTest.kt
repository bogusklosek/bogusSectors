package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.application.players.service.PlayerLocks
import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.backend.domain.repository.FakeStateRepository
import dev.klosek.sectors.common.sector.playerStateOf
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class SavePlayerStateUseCaseTest {
    private val playerId = UUID(0L, 1L)
    private val sectors = FakeSectorRepository()
    private val states = FakeStateRepository()
    private val save = SavePlayerStateUseCase(sectors = sectors, states = states, locks = PlayerLocks())
    private val worldA = FakeGateway(serial = 1)
    private val worldB = FakeGateway(serial = 2)

    init {
        sectors.save(RegisteredSector(descriptor = sectorOf("world-a"), gateway = worldA))
        sectors.save(RegisteredSector(descriptor = sectorOf("world-b"), gateway = worldB))
    }

    @Test
    fun `the first save is owned by the sending sector whatever the payload says`() {
        assertThat(save(gateway = worldA, state = playerStateOf(uuid = playerId, lastSector = "world-b"))).isTrue()

        assertThat(states.findById(playerId)?.lastSector).isEqualTo("world-a")
    }

    @Test
    fun `the owner can save again`() {
        save(gateway = worldA, state = playerStateOf(uuid = playerId))
        val newer = playerStateOf(uuid = playerId).copy(name = "Alex")

        assertThat(save(gateway = worldA, state = newer)).isTrue()

        assertThat(states.findById(playerId)).isEqualTo(newer.copy(lastSector = "world-a"))
    }

    @Test
    fun `a save from another sector is rejected and changes nothing`() {
        save(gateway = worldA, state = playerStateOf(uuid = playerId))
        val stored = states.findById(playerId)

        assertThat(save(gateway = worldB, state = playerStateOf(uuid = playerId).copy(name = "Alex"))).isFalse()

        assertThat(states.findById(playerId)).isEqualTo(stored)
    }

    @Test
    fun `a save from a gateway that is not a registered sector is rejected`() {
        assertThat(save(gateway = FakeGateway(serial = 3), state = playerStateOf(uuid = playerId))).isFalse()

        assertThat(states.findById(playerId)).isNull()
    }
}
