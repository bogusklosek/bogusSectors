package dev.klosek.sectors.backend.application.chat.usecase

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.sector.ChatMessage

class RelayChatMessageUseCase(
    private val sectors: SectorRepository,
) {

    /** Passes [message] from the sector of [gateway] to every other sector. A closed sector, or one too slow to read, misses it. */
    operator fun invoke(gateway: ClientGateway, message: ChatMessage): Unit {
        val source = sectors.findByGateway(gateway)?.descriptor?.id ?: return
        sectors.findAll()
            .filter { it.descriptor.id != source }
            .forEach { it.gateway.send(message) }
    }
}
