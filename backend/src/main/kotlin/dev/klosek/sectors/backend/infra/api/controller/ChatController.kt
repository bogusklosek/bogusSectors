package dev.klosek.sectors.backend.infra.api.controller

import dev.klosek.sectors.backend.application.chat.usecase.RelayChatMessageUseCase
import dev.klosek.sectors.backend.infra.api.packet.ConnectionGateway
import dev.klosek.sectors.backend.infra.api.packet.PacketController
import dev.klosek.sectors.backend.infra.api.packet.PacketHandler
import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.sector.ChatMessage

@PacketController
class ChatController(
    private val relayChatMessage: RelayChatMessageUseCase,
) {

    @PacketHandler
    fun relay(message: ChatMessage, connection: Connection): Unit {
        relayChatMessage(gateway = ConnectionGateway(connection), message = message)
    }
}
