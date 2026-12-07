package dev.klosek.sectors.paper.infra.backend.adapter

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.sector.ChatMessage
import dev.klosek.sectors.paper.domain.repository.ChatGateway

class BackendChatAdapter(
    private val client: BackendClient,
) : ChatGateway {

    override fun broadcast(componentJson: String): Unit {
        client.send(ChatMessage(component = componentJson))
    }
}
