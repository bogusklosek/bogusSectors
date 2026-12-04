package dev.klosek.sectors.backend.domain.repository

/** Only one proxy is supported, so there is one slot and no proxy id. */
interface ProxyRepository {
    /** Makes [gateway] the proxy; returns the previous proxy when it is another gateway, else null. */
    fun save(gateway: ClientGateway): ClientGateway?

    fun find(): ClientGateway?

    /** Clears the slot only if [gateway] is still the proxy. */
    fun remove(gateway: ClientGateway): Boolean
}
