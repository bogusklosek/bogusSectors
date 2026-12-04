package dev.klosek.sectors.common

import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketType
import dev.klosek.sectors.common.protocol.RequestType
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterResponse
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse

object SectorsProtocol {
    val packetTypes: List<PacketType> =
        listOf(
            RequestType.of<SectorRegisterRequest, SectorRegisterResponse>(),
            RequestType.of<ProxyRegisterRequest, ProxyRegisterResponse>(),
            RequestType.of<SectorListRequest, SectorListResponse>(),
            MessageType.of<SectorHeartbeat>(),
        )
}
