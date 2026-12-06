package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.sector.ChannelMessageDelivery
import dev.klosek.sectors.common.sector.ChannelMessageSend

class RelayChannelMessageUseCase(
    private val sectors: SectorRepository,
) {
    /**
     * Passes [message] from the sector of [gateway] to its target, or to every other sector, and returns how many sectors it
     * was queued for. A closed sector, or one too slow to read, misses it, as any fire-and-forget message may.
     */
    operator fun invoke(gateway: ClientGateway, message: ChannelMessageSend): Int {
        val source = sectors.findByGateway(gateway)?.descriptor?.id ?: return 0
        val delivery = ChannelMessageDelivery(channel = message.channel, payload = message.payload, source = source.value)
        val recipients = message.target?.let { target -> listOfNotNull(sectors.findById(SectorId(target))) }
            ?: sectors.findAll().filter { it.descriptor.id != source }
        return recipients.count { it.gateway.send(delivery) }
    }
}
