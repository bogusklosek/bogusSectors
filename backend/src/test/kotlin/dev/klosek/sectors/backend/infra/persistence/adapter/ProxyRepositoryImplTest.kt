package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ProxyRepositoryImplTest {
    private val repository = ProxyRepositoryImpl()

    @Test
    fun `save returns null for an empty slot`() {
        assertThat(repository.save(FakeGateway(serial = 1))).isNull()
    }

    @Test
    fun `save returns the previous proxy when it is another gateway`() {
        val old = FakeGateway(serial = 1)
        repository.save(old)

        assertThat(repository.save(FakeGateway(serial = 2))).isSameAs(old)
    }

    @Test
    fun `saving the current proxy again returns null`() {
        val gateway = FakeGateway(serial = 1)
        repository.save(gateway)

        assertThat(repository.save(gateway)).isNull()
    }

    @Test
    fun `remove clears the slot only while the gateway is still the proxy`() {
        val old = FakeGateway(serial = 1)
        val new = FakeGateway(serial = 2)
        repository.save(old)
        repository.save(new)

        assertThat(repository.remove(old)).isFalse()
        assertThat(repository.remove(new)).isTrue()
        assertThat(repository.remove(new)).isFalse()
    }

    @Test
    fun `saving another wrapper of the current proxy returns null`() {
        repository.save(ConnectionWrapper(connection = 1))

        assertThat(repository.save(ConnectionWrapper(connection = 1))).isNull()
    }

    @Test
    fun `remove matches an equal wrapper of the proxy connection`() {
        repository.save(ConnectionWrapper(connection = 1))

        assertThat(repository.remove(ConnectionWrapper(connection = 1))).isTrue()
        assertThat(repository.find()).isNull()
    }

    @Test
    fun `find is null at start`() {
        assertThat(repository.find()).isNull()
    }

    @Test
    fun `find returns the saved gateway`() {
        val gateway = FakeGateway(serial = 1)
        repository.save(gateway)

        assertThat(repository.find()).isSameAs(gateway)
    }

    @Test
    fun `find is null after remove`() {
        val gateway = FakeGateway(serial = 1)
        repository.save(gateway)
        repository.remove(gateway)

        assertThat(repository.find()).isNull()
    }
}

// Another wrapper of one connection: equal to the first, but a different instance.
private class ConnectionWrapper(private val connection: Int) : ClientGateway by FakeGateway(serial = connection) {
    override fun equals(other: Any?): Boolean = other is ConnectionWrapper && other.connection == connection

    override fun hashCode(): Int = connection
}
