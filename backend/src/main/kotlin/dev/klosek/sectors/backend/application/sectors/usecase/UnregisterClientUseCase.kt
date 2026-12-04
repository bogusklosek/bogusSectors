package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.ProxyRepository
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import org.slf4j.LoggerFactory

class UnregisterClientUseCase(
    private val sectors: SectorRepository,
    private val proxies: ProxyRepository,
) {
    private val log = LoggerFactory.getLogger(UnregisterClientUseCase::class.java)

    operator fun invoke(gateway: ClientGateway) {
        if (sectors.remove(gateway)) log.info("sector client disconnected")
        if (proxies.remove(gateway)) log.info("proxy client disconnected")
    }
}
