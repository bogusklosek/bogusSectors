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
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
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
                spawn = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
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
            SectorListResponse(sectors = listOf(sector("spawn", tps = 19.8), sector("world", tps = 20.0))),
        )
    }

    @Test
    fun heartbeatRoundTrips() {
        val type = catalogMessage<SectorHeartbeat>()

        assertRoundTrip(type.serializer, SectorHeartbeat(onlinePlayers = 12, tps = 19.95))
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

    private fun sector(id: String, tps: Double): SectorInfo =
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
            tps = tps,
        )
}
