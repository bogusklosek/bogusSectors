package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.Transfer
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.backend.domain.repository.FakeStateRepository
import dev.klosek.sectors.backend.domain.repository.FakeTransferRepository
import dev.klosek.sectors.backend.domain.service.SpawnSectorSelector
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.playerStateOf
import dev.klosek.sectors.common.transfer.SectorLocation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class RoutePlayerUseCaseTest {
    private val playerId = UUID(0L, 1L)
    private val location = SectorLocation(x = 10.5, y = 64.0, z = -3.5, yaw = 90.0f, pitch = 0.0f)
    private val clock = AtomicLong(0L)
    private val sectors = FakeSectorRepository()
    private val states = FakeStateRepository()
    private val transfers = FakeTransferRepository()
    private val route = RoutePlayerUseCase(
        sectors = sectors,
        states = states,
        transfers = transfers,
        spawnSelector = SpawnSectorSelector(sectors = sectors),
        transferTimeout = Duration.ofSeconds(10),
        nanoTime = clock::get,
    )

    @Test
    fun `a new player goes to the best spawn`() {
        register("world-b", SectorType.WORLD, stats(online = 0))
        register("spawn-busy", SectorType.SPAWN, stats(online = 10))
        register("spawn-idle", SectorType.SPAWN, stats(online = 2))

        assertThat(route(playerId)).isEqualTo(SectorId("spawn-idle"))
    }

    @Test
    fun `a new player gets no sector when no spawn sector is open`() {
        register("world-b", SectorType.WORLD, stats(online = 0))

        assertThat(route(playerId)).isNull()
    }

    @Test
    fun `a player who last left a registered world sector returns there`() {
        register("world-a", SectorType.WORLD, stats(online = 0))
        register("spawn-best", SectorType.SPAWN, stats(online = 0))
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))

        assertThat(route(playerId)).isEqualTo(SectorId("world-a"))
    }

    @Test
    fun `a player who last left a spawn sector goes to the best open spawn`() {
        register("spawn-old", SectorType.SPAWN, stats(online = 30))
        register("spawn-best", SectorType.SPAWN, stats(online = 1))
        states.save(playerStateOf(uuid = playerId, lastSector = "spawn-old"))

        assertThat(route(playerId)).isEqualTo(SectorId("spawn-best"))
    }

    @Test
    fun `a player whose last sector is gone goes to the best spawn`() {
        register("spawn-a", SectorType.SPAWN, stats(online = 0))
        states.save(playerStateOf(uuid = playerId, lastSector = "gone"))

        assertThat(route(playerId)).isEqualTo(SectorId("spawn-a"))
    }

    @Test
    fun `an unexpired pending transfer routes to its target`() {
        register("world-a", SectorType.WORLD, stats(online = 0))
        register("world-b", SectorType.WORLD, stats(online = 0))
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L))

        assertThat(route(playerId)).isEqualTo(SectorId("world-b"))
    }

    @Test
    fun `an expired pending transfer is ignored`() {
        register("world-a", SectorType.WORLD, stats(online = 0))
        register("world-b", SectorType.WORLD, stats(online = 0))
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L))
        clock.set(Duration.ofSeconds(10).toNanos())

        assertThat(route(playerId)).isEqualTo(SectorId("world-a"))
    }

    @Test
    fun `a pending transfer to a sector that is down is ignored and the player returns to their world sector`() {
        register("world-a", SectorType.WORLD, stats(online = 0))
        register("world-b", SectorType.WORLD, stats = null)
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L))

        assertThat(route(playerId)).isEqualTo(SectorId("world-a"))
    }

    @Test
    fun `a world sector that is down is not routed to and the player goes to the best spawn`() {
        register("world-a", SectorType.WORLD, stats = null)
        register("spawn-a", SectorType.SPAWN, stats(online = 0))
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))

        assertThat(route(playerId)).isEqualTo(SectorId("spawn-a"))
    }

    @Test
    fun `a refused transfer is ignored`() {
        register("world-a", SectorType.WORLD, stats(online = 0))
        register("world-b", SectorType.WORLD, stats(online = 0))
        states.save(playerStateOf(uuid = playerId, lastSector = "world-a"))
        transfers.create(Transfer(playerId = playerId, source = SectorId("world-a"), target = SectorId("world-b"), targetLocation = location, createdAtNanos = 0L, refused = true))

        assertThat(route(playerId)).isEqualTo(SectorId("world-a"))
    }

    private fun stats(online: Int): SectorStats = SectorStats(onlinePlayers = online, mspt = 5.0)

    private fun register(id: String, type: SectorType, stats: SectorStats?) {
        sectors.save(RegisteredSector(descriptor = sectorOf(id).copy(type = type), gateway = FakeGateway(serial = 1), stats = stats))
    }
}
