package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import org.slf4j.LoggerFactory

class RegisterSectorUseCase(
    private val sectors: SectorRepository,
) {
    private val log = LoggerFactory.getLogger(RegisterSectorUseCase::class.java)

    operator fun invoke(descriptor: SectorDescriptor, gateway: ClientGateway): Boolean {
        if (!gateway.isOpen) return false
        val replaced = sectors.save(RegisteredSector(descriptor = descriptor, gateway = gateway))
        replaced?.let { previous ->
            log.warn("sector {} replaced its previous session", descriptor.id.value)
            previous.gateway.disconnectReplaced()
        }
        // The close listener may have unregistered before our save: isOpen turns false before it is scheduled.
        if (!gateway.isOpen) {
            sectors.remove(gateway)
            return false
        }
        log.info("sector {} registered", descriptor.id.value)
        return true
    }
}
