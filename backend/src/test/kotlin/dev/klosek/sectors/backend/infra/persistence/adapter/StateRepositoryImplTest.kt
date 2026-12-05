package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.backend.infra.persistence.repository.StateMongoRepository
import dev.klosek.sectors.common.sector.SectorRespawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.sector.playerStateOf
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.test.context.ContextConfiguration
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mongodb.MongoDBContainer
import java.util.UUID

// Not BackendApplication: its beans need PacketServerProperties, which a Mongo slice does not load.
@DataMongoTest
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = [StateRepositoryImplTest.Config::class])
class StateRepositoryImplTest {
    @Configuration
    @AutoConfigurationPackage(basePackageClasses = [StateMongoRepository::class])
    @Import(StateRepositoryImpl::class)
    class Config

    @Autowired
    private lateinit var states: StateRepository

    @Test
    fun `a saved state is found again unchanged`() {
        val state = playerStateOf(uuid = UUID.randomUUID()).copy(
            respawnPoint = SectorRespawnPoint(x = 10.0, y = 64.0, z = -5.0, yaw = 90.0f, world = WorldType.NETHER),
            seenCredits = true,
        )
        states.save(state)

        assertThat(states.findById(state.uuid)).isEqualTo(state)
    }

    @Test
    fun `saving again overwrites the stored state`() {
        val uuid = UUID.randomUUID()
        states.save(playerStateOf(uuid = uuid, lastSector = "spawn"))
        val newer = playerStateOf(uuid = uuid, lastSector = "world-a").copy(name = "Alex")
        states.save(newer)

        assertThat(states.findById(uuid)).isEqualTo(newer)
    }

    @Test
    fun `an unknown player has no state`() {
        assertThat(states.findById(UUID.randomUUID())).isNull()
    }

    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val mongo = MongoDBContainer("mongo:8")
    }
}
