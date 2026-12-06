package dev.klosek.sectors.backend.infra.api.controller

import dev.klosek.sectors.backend.application.sectors.usecase.ListActiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RecordSectorHeartbeatUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RegisterSectorUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RelayChannelMessageUseCase
import dev.klosek.sectors.backend.domain.model.ActiveSector
import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.infra.api.packet.ConnectionGateway
import dev.klosek.sectors.backend.infra.api.packet.PacketController
import dev.klosek.sectors.backend.infra.api.packet.PacketHandler
import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterResponse
import dev.klosek.sectors.common.sector.ChannelMessageSend
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import dev.klosek.sectors.common.sector.SectorStatus
import org.slf4j.LoggerFactory

@PacketController
class SectorController(
    private val registerSector: RegisterSectorUseCase,
    private val recordSectorHeartbeat: RecordSectorHeartbeatUseCase,
    private val listActiveSectors: ListActiveSectorsUseCase,
    private val relayChannelMessage: RelayChannelMessageUseCase,
) {
    private val log = LoggerFactory.getLogger(SectorController::class.java)

    @PacketHandler
    fun register(request: SectorRegisterRequest, connection: Connection): SectorRegisterResponse {
        val descriptor = try {
            request.toDescriptor()
        } catch (invalid: IllegalArgumentException) {
            log.warn("sector {} refused: {}", request.id, invalid.message)
            return SectorRegisterResponse(accepted = false)
        }
        return SectorRegisterResponse(accepted = registerSector(descriptor, ConnectionGateway(connection)))
    }

    @PacketHandler
    fun heartbeat(message: SectorHeartbeat, connection: Connection): Unit {
        recordSectorHeartbeat(
            gateway = ConnectionGateway(connection),
            stats = SectorStats(onlinePlayers = message.onlinePlayers, mspt = message.mspt),
        )
    }

    @PacketHandler
    fun list(request: SectorListRequest): SectorListResponse =
        SectorListResponse(sectors = listActiveSectors().map { sector -> sector.toInfo() })

    @PacketHandler
    fun relay(message: ChannelMessageSend, connection: Connection): Unit {
        relayChannelMessage(gateway = ConnectionGateway(connection), message = message)
    }
}

private fun SectorRegisterRequest.toDescriptor(): SectorDescriptor =
    SectorDescriptor(
        id = SectorId(id),
        name = name,
        type = type,
        world = world,
        bounds = bounds,
        borderTriggerDistance = borderTriggerDistance,
        spawn = spawnPoint,
        maxPlayers = maxPlayers,
    )

private fun ActiveSector.toInfo(): SectorInfo =
    SectorInfo(
        id = descriptor.id.value,
        name = descriptor.name,
        type = descriptor.type,
        world = descriptor.world,
        bounds = descriptor.bounds,
        spawnPoint = descriptor.spawn,
        status = if (isFull) SectorStatus.FULL else SectorStatus.ONLINE,
        onlinePlayers = stats.onlinePlayers,
        maxPlayers = descriptor.maxPlayers,
        mspt = stats.mspt,
    )
