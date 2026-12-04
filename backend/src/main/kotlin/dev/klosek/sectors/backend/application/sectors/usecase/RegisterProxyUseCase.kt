package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.ProxyRepository
import org.slf4j.LoggerFactory

class RegisterProxyUseCase(
    private val proxies: ProxyRepository,
) {
    private val log = LoggerFactory.getLogger(RegisterProxyUseCase::class.java)

    operator fun invoke(gateway: ClientGateway): Boolean {
        if (!gateway.isOpen) return false
        proxies.save(gateway)?.let { previous ->
            log.warn("proxy registered again, closing its previous session")
            previous.disconnectReplaced()
        }
        // The close listener may have unregistered before our save: isOpen turns false before it is scheduled.
        if (!gateway.isOpen) {
            proxies.remove(gateway)
            return false
        }
        log.info("proxy registered")
        return true
    }
}
