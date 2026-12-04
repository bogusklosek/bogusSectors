package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeProxyRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RegisterProxyUseCaseTest {
    private val proxies = FakeProxyRepository()
    private val registerProxy = RegisterProxyUseCase(proxies = proxies)

    @Test
    fun `a new proxy registration replaces the old gateway`() {
        val old = FakeGateway(serial = 1)
        val new = FakeGateway(serial = 2)
        registerProxy(gateway = old)

        assertThat(registerProxy(gateway = new)).isTrue()

        assertThat(old.replacedCalls.get()).isEqualTo(1)
        assertThat(proxies.current).isSameAs(new)
    }

    @Test
    fun `registering with a closed gateway is rejected and leaves the slot free`() {
        val closed = FakeGateway(serial = 1).apply { close() }
        val next = FakeGateway(serial = 2)

        assertThat(registerProxy(gateway = closed)).isFalse()
        assertThat(proxies.current).isNull()
        assertThat(registerProxy(gateway = next)).isTrue()
        assertThat(next.replacedCalls.get()).isZero()
    }

    @Test
    fun `re-registering the current proxy does not disconnect it`() {
        val gateway = FakeGateway(serial = 1)
        registerProxy(gateway = gateway)

        assertThat(registerProxy(gateway = gateway)).isTrue()
        assertThat(gateway.replacedCalls.get()).isZero()
    }

    @Test
    fun `a gateway that closes during save is rejected and leaves no proxy`() {
        val gateway = FakeGateway(serial = 1)
        val proxies = FakeProxyRepository(onSave = { gateway.close() })

        assertThat(RegisterProxyUseCase(proxies = proxies)(gateway = gateway)).isFalse()
        assertThat(proxies.current).isNull()
    }
}
