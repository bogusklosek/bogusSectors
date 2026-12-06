package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.application.players.result.PlayerJoin
import dev.klosek.sectors.backend.application.players.service.PlayerLocks
import dev.klosek.sectors.backend.application.players.service.TransferCooldowns
import dev.klosek.sectors.backend.domain.exception.SectorNotRegisteredException
import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.Transfer
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.backend.domain.repository.FakeStateRepository
import dev.klosek.sectors.backend.domain.repository.FakeTransferRepository
import dev.klosek.sectors.common.sector.playerStateOf
import dev.klosek.sectors.common.transfer.SectorLocation
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class JoinPlayerUseCaseTest {
    private val playerId = UUID(0L, 1L)
    private val location = SectorLocation(x = 10.5, y = 64.0, z = -3.5, yaw = 90.0f, pitch = 0.0f)
    private val clock = AtomicLong(0L)
    private val sectors = FakeSectorRepository()
    private val states = FakeStateRepository()
    private val transfers = FakeTransferRepository()
    private val join = JoinPlayerUseCase(
        sectors = sectors,
        states = states,
        transfers = transfers,
        locks = PlayerLocks(),
        cooldowns = TransferCooldowns(cooldown = Duration.ofSeconds(15), nanoTime = clock::get),
        transferTimeout = Duration.ofSeconds(10),
        nanoTime = clock::get,
    )

    @Test
    fun `a new player is accepted with no state and nothing is stored`() {
        val joiner = register("world-b")

        assertThat(join(gateway = joiner, playerId = playerId)).isEqualTo(PlayerJoin.Accepted(state = null, transfer = null, transferCooldown = Duration.ZERO))
        assertThat(states.findById(playerId)).isNull()
    }

    @Test
    fun `a stored state owned by another sector is claimed by the joining sector`() {
        register("world-a")
        val joiner = register("world-b")
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))

        val claimed = playerStateOf(uuid = playerId, lastSector = "world-b")
        assertThat(join(gateway = joiner, playerId = playerId)).isEqualTo(PlayerJoin.Accepted(state = claimed, transfer = null, transferCooldown = Duration.ZERO))
        assertThat(states.findById(playerId)).isEqualTo(claimed)
    }

    @Test
    fun `a pending transfer to the joined sector is accepted, removed and starts the transfer cooldown`() {
        val joiner = register("world-b")
        val transfer = Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L)
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(transfer)

        assertThat(join(gateway = joiner, playerId = playerId)).isEqualTo(
            PlayerJoin.Accepted(
                state = playerStateOf(uuid = playerId, lastSector = "world-b"),
                transfer = transfer,
                transferCooldown = Duration.ofSeconds(15),
            ),
        )
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `a rejoin during the transfer cooldown reports the time left`() {
        val joiner = register("world-b")
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L))
        join(gateway = joiner, playerId = playerId)
        clock.set(Duration.ofSeconds(5).toNanos())

        assertThat(join(gateway = joiner, playerId = playerId))
            .isEqualTo(PlayerJoin.Accepted(state = null, transfer = null, transferCooldown = Duration.ofSeconds(10)))
    }

    @Test
    fun `an expired transfer to the joined sector is accepted without a target location`() {
        val joiner = register("world-b")
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L))
        clock.set(Duration.ofSeconds(10).toNanos())

        assertThat(join(gateway = joiner, playerId = playerId))
            .isEqualTo(PlayerJoin.Accepted(state = playerStateOf(uuid = playerId, lastSector = "world-b"), transfer = null, transferCooldown = Duration.ZERO))
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `an unexpired pending transfer to another sector refuses the join and leaves the state and transfer alone`() {
        val joiner = register("world-b")
        val stored = playerStateOf(uuid = playerId, lastSector = "world-a")
        val transfer = Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-c"), targetLocation = location, createdAtNanos = 0L)
        states.save(stored)
        transfers.create(transfer)

        assertThat(join(gateway = joiner, playerId = playerId)).isEqualTo(PlayerJoin.Refused)
        assertThat(transfers.findByPlayer(playerId)).isEqualTo(transfer)
        assertThat(states.findById(playerId)).isEqualTo(stored)
    }

    @Test
    fun `an expired pending transfer to another sector is removed and the join is accepted`() {
        val joiner = register("world-b")
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-c"), targetLocation = location, createdAtNanos = 0L))
        clock.set(Duration.ofSeconds(10).toNanos())

        assertThat(join(gateway = joiner, playerId = playerId))
            .isEqualTo(PlayerJoin.Accepted(state = playerStateOf(uuid = playerId, lastSector = "world-b"), transfer = null, transferCooldown = Duration.ZERO))
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `a refused transfer refuses a join on its target and stays stored`() {
        val joiner = register("world-b")
        val tombstone = Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L, refused = true)
        transfers.create(tombstone)

        assertThat(join(gateway = joiner, playerId = playerId)).isEqualTo(PlayerJoin.Refused)
        assertThat(transfers.findByPlayer(playerId)).isEqualTo(tombstone)
    }

    @Test
    fun `a refused transfer is dropped by a join on another sector, which is accepted without a transfer`() {
        val joiner = register("world-c")
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L, refused = true))

        assertThat(join(gateway = joiner, playerId = playerId))
            .isEqualTo(PlayerJoin.Accepted(state = playerStateOf(uuid = playerId, lastSector = "world-c"), transfer = null, transferCooldown = Duration.ZERO))
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `a join from a gateway that is not a registered sector is rejected`() {
        assertThatThrownBy { join(gateway = FakeGateway(serial = 1), playerId = playerId) }
            .isInstanceOf(SectorNotRegisteredException::class.java)
    }

    private fun register(id: String): FakeGateway {
        val gateway = FakeGateway(serial = 1)
        sectors.save(RegisteredSector(descriptor = sectorOf(id), gateway = gateway))
        return gateway
    }
}
