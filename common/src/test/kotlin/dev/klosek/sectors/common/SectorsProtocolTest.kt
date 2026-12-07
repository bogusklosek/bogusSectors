package dev.klosek.sectors.common

import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.protocol.RequestType
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterResponse
import dev.klosek.sectors.common.sector.ChannelMessageDelivery
import dev.klosek.sectors.common.sector.ChannelMessageSend
import dev.klosek.sectors.common.sector.ChatMessage
import dev.klosek.sectors.common.sector.OnlinePlayer
import dev.klosek.sectors.common.sector.PlayerFindByIdRequest
import dev.klosek.sectors.common.sector.PlayerFindByNameRequest
import dev.klosek.sectors.common.sector.PlayerFindResponse
import dev.klosek.sectors.common.sector.PlayerJoinRequest
import dev.klosek.sectors.common.sector.PlayerJoinResponse
import dev.klosek.sectors.common.sector.PlayerRouteRequest
import dev.klosek.sectors.common.sector.PlayerRouteResponse
import dev.klosek.sectors.common.sector.PlayerStateSaveRequest
import dev.klosek.sectors.common.sector.PlayerStateSaveResponse
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import dev.klosek.sectors.common.sector.SectorPlayerAdvancement
import dev.klosek.sectors.common.sector.SectorPlayerProgress
import dev.klosek.sectors.common.sector.SectorPlayerStatistic
import dev.klosek.sectors.common.sector.SectorRespawnPoint
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.sector.playerStateOf
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.PlayerTransferRequest
import dev.klosek.sectors.common.transfer.PlayerTransferResponse
import dev.klosek.sectors.common.transfer.ProxyMovePlayerRequest
import dev.klosek.sectors.common.transfer.ProxyMovePlayerResponse
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.common.types.BinaryData
import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.protobuf.ProtoBuf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SectorsProtocolTest {
    private val packetTypes = PacketTypes(SectorsProtocol.packetTypes)

    @Test
    fun catalogBuildsAndResolvesEveryEntry() {
        for (type in SectorsProtocol.packetTypes) {
            assertSame(type, packetTypes.byId(type.typeId))
        }
    }

    @Test
    fun registerRequestAndResponseRoundTrip() {
        val type = catalogRequest<SectorRegisterRequest, SectorRegisterResponse>()

        assertRoundTrip(
            type.requestSerializer,
            SectorRegisterRequest(
                id = "spawn",
                name = "Spawn",
                type = SectorType.SPAWN,
                world = WorldType.OVERWORLD,
                bounds = SectorBounds(minX = -100, minZ = -100, maxX = 100, maxZ = 100),
                borderTriggerDistance = 3.0,
                spawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
                maxPlayers = 100,
            ),
        )
        assertRoundTrip(type.responseSerializer, SectorRegisterResponse(accepted = true))
    }

    @Test
    fun proxyRegisterRequestAndResponseRoundTrip() {
        val type = catalogRequest<ProxyRegisterRequest, ProxyRegisterResponse>()

        assertRoundTrip(type.requestSerializer, ProxyRegisterRequest)
        assertRoundTrip(type.responseSerializer, ProxyRegisterResponse(accepted = false))
    }

    @Test
    fun sectorListRequestAndResponseRoundTrip() {
        val type = catalogRequest<SectorListRequest, SectorListResponse>()

        assertRoundTrip(type.requestSerializer, SectorListRequest)
        assertRoundTrip(
            type.responseSerializer,
            SectorListResponse(sectors = listOf(sector("spawn", mspt = 19.8), sector("world", mspt = 20.0))),
        )
    }

    @Test
    fun heartbeatRoundTrips() {
        val type = catalogMessage<SectorHeartbeat>()

        assertRoundTrip(type.serializer, SectorHeartbeat(onlinePlayers = 12, mspt = 23.4))
    }

    @Test
    fun playerJoinRequestAndResponseRoundTrip() {
        val type = catalogRequest<PlayerJoinRequest, PlayerJoinResponse>()

        assertRoundTrip(type.requestSerializer, PlayerJoinRequest(uuid = UUID(0L, 1L)))
        assertRoundTrip(type.responseSerializer, PlayerJoinResponse(accepted = true, state = playerStateOf()))
        assertRoundTrip(type.responseSerializer, PlayerJoinResponse(accepted = false, state = null))
        assertRoundTrip(
            type.responseSerializer,
            PlayerJoinResponse(
                accepted = true,
                state = playerStateOf().copy(respawnPoint = SectorRespawnPoint(x = 12.0, y = 65.0, z = -4.0, yaw = 90.0f, world = WorldType.OVERWORLD)),
                targetLocation = SectorLocation(x = 1.5, y = 70.0, z = -3.5, yaw = 180.0f, pitch = 0.0f),
                transferCooldownMillis = 15_000,
                arrival = TransferCause.RESPAWN,
                entities = TransferEntities(
                    vehicle = BinaryData(byteArrayOf(10, 0, 1)),
                    leashed = listOf(BinaryData(byteArrayOf(10, 0, 2)), BinaryData(byteArrayOf(10, 0, 3))),
                ),
                fromSector = "world-a",
                arrivalAction = ArrivalAction(key = "shop:open", payload = BinaryData(byteArrayOf(7))),
            ),
        )
    }

    @Test
    fun playerRouteRequestAndResponseRoundTrip() {
        val type = catalogRequest<PlayerRouteRequest, PlayerRouteResponse>()

        assertRoundTrip(type.requestSerializer, PlayerRouteRequest(uuid = UUID(0L, 1L)))
        assertRoundTrip(type.responseSerializer, PlayerRouteResponse(sector = "spawn"))
        assertRoundTrip(type.responseSerializer, PlayerRouteResponse(sector = null))
    }

    @Test
    fun playerStateSaveRequestAndResponseRoundTrip() {
        val type = catalogRequest<PlayerStateSaveRequest, PlayerStateSaveResponse>()

        assertRoundTrip(type.requestSerializer, PlayerStateSaveRequest(state = playerStateOf()))
        assertRoundTrip(type.responseSerializer, PlayerStateSaveResponse(saved = true))
    }

    @Test
    fun playerStateKeepsMissingEmptyAndFilledProgressApart() {
        val type = catalogRequest<PlayerStateSaveRequest, PlayerStateSaveResponse>()
        val filled = SectorPlayerProgress(
            advancements = listOf(SectorPlayerAdvancement(key = "minecraft:recipes/misc/stick", awardedCriteria = listOf("has_the_recipe", "has_planks"))),
            statistics = listOf(
                SectorPlayerStatistic(statistic = "minecraft:deaths", value = 3),
                SectorPlayerStatistic(statistic = "minecraft:craft_item", qualifier = "minecraft:stick", value = Int.MAX_VALUE),
            ),
        )

        for (progress in listOf(null, SectorPlayerProgress(), filled)) {
            assertRoundTrip(type.requestSerializer, PlayerStateSaveRequest(state = playerStateOf().copy(progress = progress)))
        }
    }

    @Test
    fun playerTransferRequestAndResponseRoundTrip() {
        val type = catalogRequest<PlayerTransferRequest, PlayerTransferResponse>()

        assertRoundTrip(
            type.requestSerializer,
            PlayerTransferRequest(
                uuid = UUID(0L, 1L),
                fromLocation = SectorLocation(x = 100.5, y = 64.0, z = -20.25, yaw = 90.0f, pitch = 10.0f),
                toLocation = SectorLocation(x = 101.0, y = 64.5, z = -20.0, yaw = 85.0f, pitch = 5.0f),
                state = playerStateOf(),
                cause = TransferCause.RESPAWN,
                entities = TransferEntities(leashed = listOf(BinaryData(byteArrayOf(10, 0, 4)))),
            ),
        )
        assertRoundTrip(
            type.requestSerializer,
            PlayerTransferRequest(
                uuid = UUID(0L, 1L),
                fromLocation = SectorLocation(x = 0.5, y = 64.0, z = 0.5, yaw = 0.0f, pitch = 0.0f),
                toLocation = SectorLocation(x = 1200.5, y = 70.0, z = -300.5, yaw = 0.0f, pitch = 0.0f),
                state = playerStateOf(),
                cause = TransferCause.PLUGIN,
                targetWorld = WorldType.NETHER,
                arrivalAction = ArrivalAction(key = "shop:open", payload = BinaryData(byteArrayOf(7))),
            ),
        )
        assertRoundTrip(type.responseSerializer, PlayerTransferResponse(result = TransferResult.Accepted))
        assertRoundTrip(
            type.responseSerializer,
            PlayerTransferResponse(result = TransferResult.Refused(TransferRefusedReason.PROXY_OFFLINE)),
        )
        assertRoundTrip(
            type.responseSerializer,
            PlayerTransferResponse(result = TransferResult.Cancelled),
        )
    }

    @Test
    fun channelMessagesRoundTrip() {
        val payload = BinaryData(byteArrayOf(1, 2, 3))

        assertRoundTrip(
            catalogMessage<ChannelMessageSend>().serializer,
            ChannelMessageSend(channel = "shop:prices", payload = payload, target = "world-b"),
        )
        assertRoundTrip(
            catalogMessage<ChannelMessageDelivery>().serializer,
            ChannelMessageDelivery(channel = "shop:prices", payload = payload, source = "world-a"),
        )
    }

    @Test
    fun chatMessageRoundTrips() {
        assertRoundTrip(catalogMessage<ChatMessage>().serializer, ChatMessage(component = """{"text":"hi"}"""))
    }

    @Test
    fun playerFindRequestsAndResponseRoundTrip() {
        val byId = catalogRequest<PlayerFindByIdRequest, PlayerFindResponse>()
        val byName = catalogRequest<PlayerFindByNameRequest, PlayerFindResponse>()

        assertRoundTrip(byId.requestSerializer, PlayerFindByIdRequest(uuid = UUID(0L, 1L)))
        assertRoundTrip(byName.requestSerializer, PlayerFindByNameRequest(name = "Notch"))
        assertRoundTrip(
            byId.responseSerializer,
            PlayerFindResponse(player = OnlinePlayer(uuid = UUID(0L, 1L), name = "Notch", sector = "world")),
        )
        assertRoundTrip(byName.responseSerializer, PlayerFindResponse())
    }

    @Test
    fun proxyMovePlayerRequestAndResponseRoundTrip() {
        val type = catalogRequest<ProxyMovePlayerRequest, ProxyMovePlayerResponse>()

        assertRoundTrip(type.requestSerializer, ProxyMovePlayerRequest(uuid = UUID(0L, 1L), sector = "world"))
        assertRoundTrip(type.responseSerializer, ProxyMovePlayerResponse(refusedReason = null))
        assertRoundTrip(
            type.responseSerializer,
            ProxyMovePlayerResponse(refusedReason = TransferRefusedReason.UNKNOWN_SECTOR),
        )
    }

    // The catalog entry for a class is, by construction, the type registered for that class.
    @Suppress("UNCHECKED_CAST")
    private inline fun <reified Req : Request<Res>, reified Res : Any> catalogRequest(): RequestType<Req, Res> =
        checkNotNull(packetTypes.byClass(Req::class.java)) { "${Req::class.java.name} is not in the catalog" } as RequestType<Req, Res>

    @Suppress("UNCHECKED_CAST")
    private inline fun <reified M : Message> catalogMessage(): MessageType<M> =
        checkNotNull(packetTypes.byClass(M::class.java)) { "${M::class.java.name} is not in the catalog" } as MessageType<M>

    private fun <T : Any> assertRoundTrip(serializer: KSerializer<T>, value: T) {
        val bytes = ProtoBuf.encodeToByteArray(serializer, value)

        assertEquals(value, ProtoBuf.decodeFromByteArray(serializer, bytes))
    }

    private fun sector(id: String, mspt: Double): SectorInfo =
        SectorInfo(
            id = id,
            name = "Sector $id",
            type = SectorType.WORLD,
            world = WorldType.OVERWORLD,
            bounds = SectorBounds(minX = 0, minZ = 0, maxX = 500, maxZ = 500),
            spawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
            status = SectorStatus.ONLINE,
            onlinePlayers = 7,
            maxPlayers = 100,
            mspt = mspt,
        )
}
