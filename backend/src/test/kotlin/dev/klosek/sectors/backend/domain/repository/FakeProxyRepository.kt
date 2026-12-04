package dev.klosek.sectors.backend.domain.repository

internal class FakeProxyRepository(
    private val onSave: (ClientGateway) -> Unit = {},
) : ProxyRepository {
    var current: ClientGateway? = null
        private set

    override fun save(gateway: ClientGateway): ClientGateway? {
        val previous = current
        current = gateway
        onSave(gateway)
        return previous?.takeIf { it !== gateway }
    }

    override fun find(): ClientGateway? = current

    override fun remove(gateway: ClientGateway): Boolean {
        if (current !== gateway) return false
        current = null
        return true
    }
}
