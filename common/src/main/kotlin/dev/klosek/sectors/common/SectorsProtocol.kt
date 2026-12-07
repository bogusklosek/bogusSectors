package dev.klosek.sectors.common

import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketType
import dev.klosek.sectors.common.protocol.RequestType
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterResponse
import dev.klosek.sectors.common.sector.ChannelMessageDelivery
import dev.klosek.sectors.common.sector.ChannelMessageSend
import dev.klosek.sectors.common.sector.ChatMessage
import dev.klosek.sectors.common.sector.PlayerFindByIdRequest
import dev.klosek.sectors.common.sector.PlayerFindByNameRequest
import dev.klosek.sectors.common.sector.PlayerFindResponse
import dev.klosek.sectors.common.sector.PlayerJoinRequest
import dev.klosek.sectors.common.sector.PlayerJoinResponse
import dev.klosek.sectors.common.sector.PlayerRouteRequest
import dev.klosek.sectors.common.sector.PlayerRouteResponse
import dev.klosek.sectors.common.sector.PlayerStateSaveRequest
import dev.klosek.sectors.common.sector.PlayerStateSaveResponse
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import dev.klosek.sectors.common.transfer.PlayerTransferRequest
import dev.klosek.sectors.common.transfer.PlayerTransferResponse
import dev.klosek.sectors.common.transfer.ProxyMovePlayerRequest
import dev.klosek.sectors.common.transfer.ProxyMovePlayerResponse

object SectorsProtocol {
    val packetTypes: List<PacketType> =
        listOf(
            RequestType.of<SectorRegisterRequest, SectorRegisterResponse>(),
            RequestType.of<ProxyRegisterRequest, ProxyRegisterResponse>(),
            RequestType.of<SectorListRequest, SectorListResponse>(),
            MessageType.of<SectorHeartbeat>(),
            RequestType.of<PlayerJoinRequest, PlayerJoinResponse>(),
            RequestType.of<PlayerRouteRequest, PlayerRouteResponse>(),
            RequestType.of<PlayerStateSaveRequest, PlayerStateSaveResponse>(),
            RequestType.of<PlayerTransferRequest, PlayerTransferResponse>(),
            RequestType.of<ProxyMovePlayerRequest, ProxyMovePlayerResponse>(),
            MessageType.of<ChannelMessageSend>(),
            MessageType.of<ChannelMessageDelivery>(),
            MessageType.of<ChatMessage>(),
            RequestType.of<PlayerFindByIdRequest, PlayerFindResponse>(),
            RequestType.of<PlayerFindByNameRequest, PlayerFindResponse>(),
        )
}
