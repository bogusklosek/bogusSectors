package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.sector.ChannelMessageDelivery
import dev.klosek.sectors.common.sector.ChannelMessageSend
import org.slf4j.LoggerFactory

class RelayChannelMessageUseCase(
    private val sectors: SectorRepository,
) {
    private val log = LoggerFactory.getLogger(RelayChannelMessageUseCase::class.java)

    /**
     * Passes [message] from the sector of [gateway] to its target, or to every other sector, and returns how many sectors it
     * was queued for. A closed sector, or one too slow to read, misses it, as any fire-and-forget message may.
     * A message over the frame limit is dropped for every sector.
     */
    operator fun invoke(gateway: ClientGateway, message: ChannelMessageSend): Int {
        val source = sectors.findByGateway(gateway)?.descriptor?.id ?: return 0
        val delivery = ChannelMessageDelivery(channel = message.channel, payload = message.payload, source = source.value)
        val recipients = message.target?.let { target -> listOfNotNull(sectors.findById(SectorId(target))) }
            ?: sectors.findAll().filter { it.descriptor.id != source }
        return try {
            recipients.count { it.gateway.send(delivery) }
        } catch (tooLarge: IllegalArgumentException) {
            log.warn("dropped a message on channel {} from sector {}: {}", message.channel, source.value, tooLarge.message)
            0
        }
    }
}
