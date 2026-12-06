package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.ProxyRepository
import java.util.concurrent.atomic.AtomicReference

class ProxyRepositoryImpl : ProxyRepository {
    private val proxy = AtomicReference<ClientGateway?>(null)

    override fun save(gateway: ClientGateway): ClientGateway? =
        proxy.getAndSet(gateway)?.takeIf { previous -> previous != gateway }

    override fun find(): ClientGateway? = proxy.get()

    override fun remove(gateway: ClientGateway): Boolean {
        while (true) {
            val current = proxy.get()
            if (current != gateway) return false
            if (proxy.compareAndSet(current, null)) return true
        }
    }
}
