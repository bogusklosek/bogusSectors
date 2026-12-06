package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.application.players.service.PlayerLocks
import dev.klosek.sectors.backend.application.players.service.TransferCooldowns
import dev.klosek.sectors.backend.domain.exception.StateStorageException
import dev.klosek.sectors.backend.domain.exception.TransferOutcomeUnknownException
import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeProxyRepository
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.backend.domain.repository.FakeStateRepository
import dev.klosek.sectors.backend.domain.repository.FakeTransferRepository
import dev.klosek.sectors.backend.domain.service.PortalDestinationResolver
import dev.klosek.sectors.backend.domain.service.SpawnSectorSelector
import dev.klosek.sectors.backend.domain.service.TransferDestinationResolver
import dev.klosek.sectors.common.connection.OverloadedException
import dev.klosek.sectors.common.connection.RequestTimeoutException
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.SectorRespawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.sector.playerStateOf
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.ProxyMovePlayerRequest
import dev.klosek.sectors.common.transfer.ProxyMovePlayerResponse
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.common.types.BinaryData
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class TransferPlayerUseCaseTest {
    private val playerId = UUID(0L, 1L)
    // world-a ends at x = 101, where world-b starts; the player walks east into the 3-block trigger zone.
    private val worldB = sectorOf("world-b").copy(bounds = SectorBounds(minX = 101, minZ = 0, maxX = 201, maxZ = 100))
    private val from = SectorLocation(x = 97.5, y = 64.0, z = 50.5, yaw = -90.0f, pitch = 0.0f)
    private val towardsWorldB = from.copy(x = 98.0)
    private val clock = AtomicLong(0L)
    private val sectors = FakeSectorRepository()
    private val states = FakeStateRepository()
    private val transfers = FakeTransferRepository()
    private val proxies = FakeProxyRepository()
    private val source = FakeGateway(serial = 1)
    private val forwarded = mutableListOf<Request<*>>()
    private var proxyAnswer: (Request<*>) -> Any = { ProxyMovePlayerResponse() }
    private val proxy = FakeGateway(serial = 2, onRequest = { request -> forwarded += request; proxyAnswer(request) })
    private val cooldowns = TransferCooldowns(cooldown = Duration.ofSeconds(15), nanoTime = clock::get)
    private val transferPlayer = TransferPlayerUseCase(
        sectors = sectors,
        destinations = TransferDestinationResolver(sectors),
        portals = PortalDestinationResolver(sectors = sectors, spawns = SpawnSectorSelector(sectors = sectors)),
        states = states,
        transfers = transfers,
        proxies = proxies,
        locks = PlayerLocks(),
        cooldowns = cooldowns,
        transferTimeout = Duration.ofSeconds(10),
        executor = Executor { it.run() },
        nanoTime = clock::get,
    )

    init {
        sectors.save(RegisteredSector(descriptor = sectorOf("world-a"), gateway = source, stats = idle()))
        sectors.save(RegisteredSector(descriptor = worldB, gateway = FakeGateway(serial = 3), stats = idle()))
        proxies.save(proxy)
    }

    @Test
    fun `a sender that is not a registered sector is refused as player not found`() {
        assertThat(attempt(gateway = FakeGateway(serial = 9)))
            .isEqualTo(TransferResult.Refused(TransferRefusedReason.PLAYER_NOT_FOUND))
    }

    @Test
    fun `a move towards no sector is refused as an unknown sector`() {
        assertThat(attempt(to = from.copy(x = 97.0))).isEqualTo(TransferResult.Refused(TransferRefusedReason.UNKNOWN_SECTOR))
    }

    @Test
    fun `a target without stats is refused as offline`() {
        sectors.save(RegisteredSector(descriptor = worldB, gateway = FakeGateway(serial = 4), stats = null))

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.SECTOR_OFFLINE))
    }

    @Test
    fun `a full target is refused`() {
        sectors.save(RegisteredSector(descriptor = worldB, gateway = FakeGateway(serial = 4), stats = idle(online = 50)))

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.FULL))
    }

    @Test
    fun `a closed proxy is refused before the target's slot is reserved`() {
        proxy.close()

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.PROXY_OFFLINE))
        assertThat(sectors.findById(SectorId("world-b"))?.reservedSlots).isEqualTo(0)
    }

    @Test
    fun `a transfer reserves a slot on the target so a second one to the last free slot is refused full`() {
        sectors.save(RegisteredSector(descriptor = worldB.copy(maxPlayers = 1), gateway = FakeGateway(serial = 3), stats = idle()))

        assertThat(attempt()).isEqualTo(TransferResult.Accepted)
        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.FULL))
    }

    @Test
    fun `a closed proxy refuses the transfer`() {
        proxy.close()

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.PROXY_OFFLINE))
    }

    @Test
    fun `a player store failure refuses the transfer as storage unavailable before the proxy is asked`() {
        states.failure = StateStorageException(RuntimeException("mongo is down"))

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.STORAGE_UNAVAILABLE))
        assertThat(forwarded).isEmpty()
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `a player owned by another sector cannot be transferred`() {
        states.save(playerStateOf(uuid = playerId, lastSector = "world-c"))

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.PLAYER_NOT_FOUND))
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `an accepted transfer saves the state to the source and keeps the transfer stored`() {
        assertThat(attempt()).isEqualTo(TransferResult.Accepted)

        assertThat(states.findById(playerId)).isEqualTo(playerStateOf(uuid = playerId, lastSector = "world-a"))
        assertThat(transfers.findByPlayer(playerId)?.target).isEqualTo(SectorId("world-b"))
        assertThat(transfers.findByPlayer(playerId)?.targetLocation).isEqualTo(towardsWorldB.copy(x = 105.0))
        assertThat(forwarded).containsExactly(ProxyMovePlayerRequest(uuid = playerId, sector = "world-b"))
    }

    @Test
    fun `a second transfer while one is pending is refused`() {
        attempt()

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.ALREADY_TRANSFERRING))
    }

    @Test
    fun `an expired pending transfer is replaced`() {
        attempt()
        clock.set(Duration.ofSeconds(10).toNanos())

        assertThat(attempt()).isEqualTo(TransferResult.Accepted)
        assertThat(transfers.findByPlayer(playerId)?.createdAtNanos).isEqualTo(Duration.ofSeconds(10).toNanos())
    }

    @Test
    fun `a refusal from the proxy is returned and leaves a refused tombstone on the target`() {
        proxyAnswer = { ProxyMovePlayerResponse(refusedReason = TransferRefusedReason.FULL) }

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.FULL))
        assertThat(transfers.findByPlayer(playerId)?.refused).isTrue()
    }

    @Test
    fun `a new transfer replaces a refused tombstone`() {
        proxyAnswer = { ProxyMovePlayerResponse(refusedReason = TransferRefusedReason.FULL) }
        attempt()
        proxyAnswer = { ProxyMovePlayerResponse() }

        assertThat(attempt()).isEqualTo(TransferResult.Accepted)
        assertThat(transfers.findByPlayer(playerId)?.refused).isFalse()
    }

    @Test
    fun `a proxy request that was never sent refuses the transfer as proxy offline and leaves a refused tombstone`() {
        proxyAnswer = { throw OverloadedException("over the write watermark") }

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.PROXY_OFFLINE))
        assertThat(transfers.findByPlayer(playerId)?.refused).isTrue()
    }

    @Test
    fun `a proxy request that times out keeps the transfer because the proxy may still move the player`() {
        proxyAnswer = { throw RequestTimeoutException("no response in time") }

        assertThatThrownBy { attempt() }.hasCauseInstanceOf(TransferOutcomeUnknownException::class.java)
        assertThat(transfers.findByPlayer(playerId)?.target).isEqualTo(SectorId("world-b"))
    }

    @Test
    fun `a sector offline refusal after the target already joined hands the player back to the source`() {
        proxyAnswer = { targetJoinsThenRefuses(TransferRefusedReason.SECTOR_OFFLINE) }

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.SECTOR_OFFLINE))
        assertThat(states.findById(playerId)?.lastSector).isEqualTo("world-a")
    }

    @Test
    fun `any other refusal after the target already joined hands the player back to the source`() {
        proxyAnswer = { targetJoinsThenRefuses(TransferRefusedReason.ALREADY_TRANSFERRING) }

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.ALREADY_TRANSFERRING))
        assertThat(states.findById(playerId)?.lastSector).isEqualTo("world-a")
    }

    @Test
    fun `an already in sector refusal leaves no tombstone`() {
        proxyAnswer = { ProxyMovePlayerResponse(refusedReason = TransferRefusedReason.ALREADY_IN_SECTOR) }

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.ALREADY_IN_SECTOR))
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `an already in sector refusal after the target already joined keeps the player on the target`() {
        proxyAnswer = { targetJoinsThenRefuses(TransferRefusedReason.ALREADY_IN_SECTOR) }

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.ALREADY_IN_SECTOR))
        assertThat(states.findById(playerId)?.lastSector).isEqualTo("world-b")
    }

    @Test
    fun `a player on transfer cooldown is refused`() {
        cooldowns.start(playerId)

        assertThat(attempt()).isEqualTo(TransferResult.Refused(TransferRefusedReason.TRANSFER_COOLDOWN))
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `a respawn transfer ignores the cooldown and keeps the entities that travel with the player`() {
        cooldowns.start(playerId)
        val entities = TransferEntities(vehicle = BinaryData(byteArrayOf(1)), leashed = listOf(BinaryData(byteArrayOf(2))))
        val respawnPoint = SectorRespawnPoint(x = 150.0, y = 64.0, z = 50.0, yaw = 0.0f, world = WorldType.OVERWORLD)

        assertThat(attempt(cause = TransferCause.RESPAWN, state = playerStateOf(uuid = playerId).copy(respawnPoint = respawnPoint), entities = entities))
            .isEqualTo(TransferResult.Accepted)
        assertThat(transfers.findByPlayer(playerId)?.cause).isEqualTo(TransferCause.RESPAWN)
        assertThat(transfers.findByPlayer(playerId)?.entities).isEqualTo(entities)
    }

    @Test
    fun `a nether portal transfer goes to the nether sector holding the point scaled by 1 over 8`() {
        sectors.save(RegisteredSector(descriptor = sectorOf("nether").copy(world = WorldType.NETHER), gateway = FakeGateway(serial = 5), stats = idle()))

        assertThat(attempt(cause = TransferCause.NETHER_PORTAL)).isEqualTo(TransferResult.Accepted)
        assertThat(transfers.findByPlayer(playerId)?.target).isEqualTo(SectorId("nether"))
        assertThat(transfers.findByPlayer(playerId)?.targetLocation?.x).isEqualTo(12.1875)
        assertThat(transfers.findByPlayer(playerId)?.targetLocation?.z).isEqualTo(6.3125)
    }

    @Test
    fun `an end gateway leading into the source sector is refused as already in sector`() {
        assertThat(attempt(to = from.copy(x = 50.0), cause = TransferCause.END_GATEWAY))
            .isEqualTo(TransferResult.Refused(TransferRefusedReason.ALREADY_IN_SECTOR))
    }

    @Test
    fun `a nether portal transfer during the cooldown is refused`() {
        cooldowns.start(playerId)

        assertThat(attempt(cause = TransferCause.NETHER_PORTAL)).isEqualTo(TransferResult.Refused(TransferRefusedReason.TRANSFER_COOLDOWN))
        assertThat(transfers.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `a plugin transfer goes to the sector of the target world holding the point`() {
        sectors.save(RegisteredSector(descriptor = sectorOf("nether").copy(world = WorldType.NETHER), gateway = FakeGateway(serial = 5), stats = idle()))
        val target = from.copy(x = 50.5, z = 40.5)

        assertThat(attempt(to = target, cause = TransferCause.PLUGIN, targetWorld = WorldType.NETHER)).isEqualTo(TransferResult.Accepted)
        assertThat(transfers.findByPlayer(playerId)?.target).isEqualTo(SectorId("nether"))
        assertThat(transfers.findByPlayer(playerId)?.targetLocation).isEqualTo(target)
    }

    @Test
    fun `a plugin transfer without a target world is refused as an unknown sector`() {
        assertThat(attempt(cause = TransferCause.PLUGIN)).isEqualTo(TransferResult.Refused(TransferRefusedReason.UNKNOWN_SECTOR))
    }

    @Test
    fun `the transfer keeps the arrival action for the target`() {
        val action = ArrivalAction(key = "shop:open", payload = BinaryData(byteArrayOf(7)))

        assertThat(attempt(arrivalAction = action)).isEqualTo(TransferResult.Accepted)
        assertThat(transfers.findByPlayer(playerId)?.arrivalAction).isEqualTo(action)
    }

    private fun targetJoinsThenRefuses(reason: TransferRefusedReason): ProxyMovePlayerResponse {
        transfers.findByPlayer(playerId)?.let { transfers.remove(it) }
        states.save(playerStateOf(uuid = playerId, lastSector = "world-b"))
        return ProxyMovePlayerResponse(refusedReason = reason)
    }

    private fun idle(online: Int = 0): SectorStats = SectorStats(onlinePlayers = online, mspt = 5.0)

    private fun attempt(
        gateway: ClientGateway = source,
        to: SectorLocation = towardsWorldB,
        state: PlayerState = playerStateOf(uuid = playerId),
        cause: TransferCause = TransferCause.MOVE,
        entities: TransferEntities = TransferEntities(),
        targetWorld: WorldType? = null,
        arrivalAction: ArrivalAction? = null,
    ): TransferResult =
        transferPlayer(
            gateway = gateway,
            playerId = playerId,
            fromLocation = from,
            toLocation = to,
            state = state,
            cause = cause,
            entities = entities,
            targetWorld = targetWorld,
            arrivalAction = arrivalAction,
        ).get(5, TimeUnit.SECONDS)
}
