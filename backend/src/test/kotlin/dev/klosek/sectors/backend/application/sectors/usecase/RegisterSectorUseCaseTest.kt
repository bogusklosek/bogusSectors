package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RegisterSectorUseCaseTest {
    private val spawn = sectorOf("spawn")
    private val sectors = FakeSectorRepository()
    private val registerSector = RegisterSectorUseCase(sectors = sectors)

    @Test
    fun `a closed gateway is rejected and leaves no entry`() {
        val closed = FakeGateway(serial = 1).apply { close() }

        assertThat(registerSector(descriptor = spawn, gateway = closed)).isFalse()
        assertThat(sectors.findAll()).isEmpty()
    }

    @Test
    fun `an open gateway is registered`() {
        val gateway = FakeGateway(serial = 1)

        assertThat(registerSector(descriptor = spawn, gateway = gateway)).isTrue()
        assertThat(sectors.findByGateway(gateway)?.descriptor).isEqualTo(spawn)
    }

    @Test
    fun `re-registering an id from a new gateway replaces the old session`() {
        val old = FakeGateway(serial = 1)
        val new = FakeGateway(serial = 2)
        registerSector(descriptor = spawn, gateway = old)

        assertThat(registerSector(descriptor = spawn, gateway = new)).isTrue()

        assertThat(sectors.findByGateway(old)).isNull()
        assertThat(sectors.findByGateway(new)?.descriptor).isEqualTo(spawn)
    }

    @Test
    fun `the replaced gateway is disconnected exactly once`() {
        val old = FakeGateway(serial = 1)
        registerSector(descriptor = spawn, gateway = old)

        registerSector(descriptor = spawn, gateway = FakeGateway(serial = 2))

        assertThat(old.replacedCalls.get()).isEqualTo(1)
    }

    @Test
    fun `a gateway that closes during save is rejected and leaves no entry`() {
        val gateway = FakeGateway(serial = 1)
        val racing = FakeSectorRepository(onSave = { gateway.close() })

        assertThat(RegisterSectorUseCase(sectors = racing)(descriptor = spawn, gateway = gateway)).isFalse()
        assertThat(racing.findAll()).isEmpty()
    }
}
