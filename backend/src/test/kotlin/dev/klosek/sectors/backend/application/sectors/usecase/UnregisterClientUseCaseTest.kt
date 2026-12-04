package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeProxyRepository
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class UnregisterClientUseCaseTest {
    private val spawn = sectorOf("spawn")
    private val sectors = FakeSectorRepository()
    private val proxies = FakeProxyRepository()
    private val unregisterClient = UnregisterClientUseCase(sectors = sectors, proxies = proxies)

    @Test
    fun `unregister removes the sector entry and a second call finds nothing`() {
        val gateway = FakeGateway(serial = 1)
        sectors.save(RegisteredSector(descriptor = spawn, gateway = gateway))

        unregisterClient(gateway = gateway)
        unregisterClient(gateway = gateway)

        assertThat(sectors.findAll()).isEmpty()
    }

    @Test
    fun `unregister removes the proxy registration`() {
        val gateway = FakeGateway(serial = 1)
        proxies.save(gateway)

        unregisterClient(gateway = gateway)

        assertThat(proxies.current).isNull()
    }

    @Test
    fun `unregistering a replaced sector session keeps the new entry`() {
        val old = FakeGateway(serial = 1)
        val new = FakeGateway(serial = 2)
        sectors.save(RegisteredSector(descriptor = spawn, gateway = old))
        sectors.save(RegisteredSector(descriptor = spawn, gateway = new))

        unregisterClient(gateway = old)

        assertThat(sectors.findByGateway(new)?.descriptor).isEqualTo(spawn)
    }

    @Test
    fun `unregistering a replaced proxy keeps the new registration`() {
        val old = FakeGateway(serial = 1)
        val new = FakeGateway(serial = 2)
        proxies.save(old)
        proxies.save(new)

        unregisterClient(gateway = old)

        assertThat(proxies.current).isSameAs(new)
    }
}
