package dev.klosek.sectors.paper.infra.paper.api

import dev.klosek.sectors.api.ArrivalAction
import dev.klosek.sectors.api.DataCodec
import dev.klosek.sectors.api.NetworkPlayer
import dev.klosek.sectors.api.PlayerDataKey
import dev.klosek.sectors.api.Sector
import dev.klosek.sectors.api.SectorBounds
import dev.klosek.sectors.api.SectorChannel
import dev.klosek.sectors.api.SectorPosition
import dev.klosek.sectors.api.SectorType
import dev.klosek.sectors.api.Sectors
import dev.klosek.sectors.api.SectorsKey
import dev.klosek.sectors.api.TeleportResult
import dev.klosek.sectors.api.TransferCause
import dev.klosek.sectors.api.WorldType
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.sector.ChannelMessageSend
import dev.klosek.sectors.common.sector.OnlinePlayer
import dev.klosek.sectors.common.sector.PlayerFindByIdRequest
import dev.klosek.sectors.common.sector.PlayerFindByNameRequest
import dev.klosek.sectors.common.sector.PlayerFindResponse
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.common.types.BinaryData
import dev.klosek.sectors.paper.application.service.ActiveSectors
import dev.klosek.sectors.paper.application.service.PlayerDataStore
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import dev.klosek.sectors.paper.infra.paper.listener.TransferStarter
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.function.BiConsumer
import kotlin.math.floor
import dev.klosek.sectors.common.sector.SectorBounds as NetworkSectorBounds
import dev.klosek.sectors.common.sector.SectorType as NetworkSectorType
import dev.klosek.sectors.common.sector.WorldType as NetworkWorldType
import dev.klosek.sectors.common.transfer.ArrivalAction as NetworkArrivalAction
import dev.klosek.sectors.common.transfer.TransferCause as NetworkTransferCause

/** The [Sectors] service other plugins load from the ServicesManager. */
class PaperSectorsApi(
    private val server: Server,
    private val world: World,
    private val registration: SectorRegisterRequest,
    private val activeSectors: ActiveSectors,
    private val transfers: TransferStarter,
    private val playerData: PlayerDataStore,
    private val transferringPlayers: TransferringPlayers,
    private val arrivals: PaperArrivals,
    private val channelReceivers: ChannelReceivers,
    private val client: BackendClient,
    private val serverThread: Executor,
) : Sectors {
    private val registeredKeys = ConcurrentHashMap.newKeySet<SectorsKey>()

    override fun currentSector(): Sector =
        Sector(
            registration.id,
            registration.name,
            registration.type.toApi(),
            registration.world.toApi(),
            registration.bounds.toApi(),
            registration.spawnPoint.toApi(registration.world),
            server.onlinePlayers.size,
            registration.maxPlayers,
            server.averageTickTime,
        )

    override fun sectors(): List<Sector> = activeSectors.all().map { it.toApi() }

    override fun sector(id: String): Sector? = activeSectors.all().firstOrNull { it.id == id }?.toApi()

    override fun sectorAt(world: WorldType, x: Double, z: Double): Sector? =
        activeSectors.sectorAt(world = world.toNetwork(), blockX = floor(x).toInt(), blockZ = floor(z).toInt())?.toApi()

    override fun isTransferring(player: Player): Boolean {
        check(server.isPrimaryThread) { "isTransferring must be called on the server thread" }
        return transferringPlayers.isTransferring(player.uniqueId)
    }

    override fun findPlayer(id: UUID): CompletableFuture<NetworkPlayer?> = find(PlayerFindByIdRequest(id))

    override fun findPlayer(name: String): CompletableFuture<NetworkPlayer?> = find(PlayerFindByNameRequest(name))

    override fun teleport(player: Player, position: SectorPosition): CompletableFuture<TeleportResult> =
        moveTo(player = player, position = position, arrivalAction = null)

    override fun <T : Any> teleport(
        player: Player,
        position: SectorPosition,
        action: ArrivalAction<T>,
        payload: T,
    ): CompletableFuture<TeleportResult> =
        moveTo(player = player, position = position, arrivalAction = arrivals.encode(action = action, payload = payload))

    override fun <T : Any> registerPlayerData(key: SectorsKey, codec: DataCodec<T>): PlayerDataKey<T> {
        check(registeredKeys.add(key)) { "player data $key is registered already" }
        return PaperPlayerDataKey(sectorsKey = key, codec = codec, store = playerData)
    }

    override fun <T : Any> registerArrivalAction(key: SectorsKey, codec: DataCodec<T>, handler: BiConsumer<Player, T>): ArrivalAction<T> =
        arrivals.register(key = key, codec = codec, handler = handler)

    override fun <T : Any> registerChannel(key: SectorsKey, codec: DataCodec<T>, handler: BiConsumer<String, T>): SectorChannel<T> {
        channelReceivers.listen(key = key, codec = codec, handler = handler)
        return PaperSectorChannel(key = key, codec = codec, client = client)
    }

    // handleAsync, unlike thenApplyAsync, moves a failure to the server thread too.
    private fun find(request: Request<PlayerFindResponse>): CompletableFuture<NetworkPlayer?> =
        client.request(request).handleAsync({ response, failure ->
            if (failure != null) throw CompletionException(failure)
            response.player?.toApi()
        }, serverThread)

    private fun moveTo(player: Player, position: SectorPosition, arrivalAction: NetworkArrivalAction?): CompletableFuture<TeleportResult> {
        check(server.isPrimaryThread) { "teleport must be called on the server thread" }
        // The transfer carries the state captured before this move, so a move now would not be saved.
        if (transferringPlayers.isTransferring(player.uniqueId)) return CompletableFuture.completedFuture(TeleportResult.ALREADY_TRANSFERRING)
        val targetWorld = position.world().toNetwork()
        val blockX = floor(position.x()).toInt()
        val blockZ = floor(position.z()).toInt()
        if (targetWorld == registration.world && registration.bounds.contains(blockX = blockX, blockZ = blockZ)) {
            val location = Location(world, position.x(), position.y(), position.z(), position.yaw(), position.pitch())
            return player.teleportAsync(location).thenApply { teleported ->
                if (teleported) arrivalAction?.let { arrivals.run(player = player, action = it) }
                if (teleported) TeleportResult.TELEPORTED else TeleportResult.CANCELLED
            }
        }
        // Checked here, so a teleport to nowhere neither captures the player nor puts them on cooldown.
        if (activeSectors.sectorAt(world = targetWorld, blockX = blockX, blockZ = blockZ) == null) {
            return CompletableFuture.completedFuture(TeleportResult.NO_SECTOR)
        }
        val to = SectorLocation(x = position.x(), y = position.y(), z = position.z(), yaw = position.yaw(), pitch = position.pitch())
        return transfers.startTo(player = player, world = targetWorld, to = to, arrivalAction = arrivalAction).handle { result, failure ->
            val cause = failure?.let { (it as? CompletionException)?.cause ?: it }
            when {
                cause is TransferNotSentException -> TeleportResult.UNAVAILABLE
                cause != null -> throw CompletionException(cause)
                else -> result.toTeleportResult()
            }
        }
    }
}

private class PaperPlayerDataKey<T : Any>(
    private val sectorsKey: SectorsKey,
    private val codec: DataCodec<T>,
    private val store: PlayerDataStore,
) : PlayerDataKey<T> {
    private val storeKey = sectorsKey.toString()

    override fun key(): SectorsKey = sectorsKey

    override fun get(player: Player): T? = store.get(playerId = player.uniqueId, key = storeKey, decode = codec::decode)

    override fun set(player: Player, value: T?): Unit =
        store.set(playerId = player.uniqueId, key = storeKey, value = value, encode = codec::encode)
}

// Best effort, as SectorChannel documents: BackendClient.send drops the message while the backend is unreachable or backed up.
private class PaperSectorChannel<T : Any>(
    private val key: SectorsKey,
    private val codec: DataCodec<T>,
    private val client: BackendClient,
) : SectorChannel<T> {

    override fun key(): SectorsKey = key

    override fun sendToAll(message: T): Boolean = send(message = message, target = null)

    override fun sendTo(sectorId: String, message: T): Boolean = send(message = message, target = sectorId)

    private fun send(message: T, target: String?): Boolean {
        val payload = codec.encode(message)
        require(payload.size <= MAX_PAYLOAD_BYTES) { "message on channel $key is ${payload.size} bytes, more than $MAX_PAYLOAD_BYTES" }
        return client.send(ChannelMessageSend(channel = key.toString(), payload = BinaryData(payload), target = target))
    }
}

private fun TransferResult.toTeleportResult(): TeleportResult =
    when (this) {
        TransferResult.Accepted -> TeleportResult.TRANSFERRED
        TransferResult.Cancelled -> TeleportResult.CANCELLED
        is TransferResult.Refused -> when (reason) {
            TransferRefusedReason.FULL -> TeleportResult.TARGET_FULL
            TransferRefusedReason.UNKNOWN_SECTOR,
            TransferRefusedReason.SECTOR_OFFLINE,
            -> TeleportResult.NO_SECTOR
            TransferRefusedReason.TRANSFER_COOLDOWN -> TeleportResult.ON_COOLDOWN
            TransferRefusedReason.ALREADY_TRANSFERRING -> TeleportResult.ALREADY_TRANSFERRING
            TransferRefusedReason.ALREADY_IN_SECTOR,
            TransferRefusedReason.PLAYER_NOT_FOUND,
            TransferRefusedReason.PLAYER_OFFLINE,
            TransferRefusedReason.PROXY_OFFLINE,
            TransferRefusedReason.STORAGE_UNAVAILABLE,
            -> TeleportResult.UNAVAILABLE
        }
    }

// Java records take no named arguments, so the order follows the components, here and in currentSector().
private fun SectorInfo.toApi(): Sector =
    Sector(
        id,
        name,
        type.toApi(),
        world.toApi(),
        bounds.toApi(),
        spawnPoint.toApi(world),
        onlinePlayers,
        maxPlayers,
        mspt,
    )

private fun SpawnPoint.toApi(world: NetworkWorldType): SectorPosition =
    SectorPosition(world.toApi(), x.toDouble(), y.toDouble(), z.toDouble(), yaw.toFloat(), pitch.toFloat())

private fun OnlinePlayer.toApi(): NetworkPlayer = NetworkPlayer(uuid, name, sector)

private fun NetworkSectorBounds.toApi(): SectorBounds = SectorBounds(minX, minZ, maxX, maxZ)

private fun NetworkSectorType.toApi(): SectorType =
    when (this) {
        NetworkSectorType.SPAWN -> SectorType.SPAWN
        NetworkSectorType.WORLD -> SectorType.WORLD
    }

private fun NetworkWorldType.toApi(): WorldType =
    when (this) {
        NetworkWorldType.OVERWORLD -> WorldType.OVERWORLD
        NetworkWorldType.NETHER -> WorldType.NETHER
        NetworkWorldType.THE_END -> WorldType.THE_END
    }

private fun WorldType.toNetwork(): NetworkWorldType =
    when (this) {
        WorldType.OVERWORLD -> NetworkWorldType.OVERWORLD
        WorldType.NETHER -> NetworkWorldType.NETHER
        WorldType.THE_END -> NetworkWorldType.THE_END
    }

internal fun NetworkTransferCause.toApi(): TransferCause =
    when (this) {
        NetworkTransferCause.MOVE -> TransferCause.MOVE
        NetworkTransferCause.NETHER_PORTAL -> TransferCause.NETHER_PORTAL
        NetworkTransferCause.END_PORTAL -> TransferCause.END_PORTAL
        NetworkTransferCause.END_GATEWAY -> TransferCause.END_GATEWAY
        NetworkTransferCause.RESPAWN -> TransferCause.RESPAWN
        NetworkTransferCause.PLUGIN -> TransferCause.PLUGIN
    }
