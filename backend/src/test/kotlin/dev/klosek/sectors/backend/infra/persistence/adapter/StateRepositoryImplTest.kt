package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.exception.StateStorageException
import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.backend.infra.persistence.document.PlayerStateDocument
import dev.klosek.sectors.backend.infra.persistence.mapper.toDocument
import dev.klosek.sectors.backend.infra.persistence.repository.StateMongoRepository
import dev.klosek.sectors.common.sector.SectorPlayerProgress
import dev.klosek.sectors.common.sector.SectorRespawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.sector.playerStateOf
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.bson.Document
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.test.context.ContextConfiguration
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mongodb.MongoDBContainer
import java.lang.reflect.Proxy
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

    @Autowired
    private lateinit var mongo: MongoTemplate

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
    fun `a state saved before progress was synced loads without progress`() {
        val uuid = UUID.randomUUID()
        val stored = Document()
        mongo.converter.write(playerStateOf(uuid = uuid).toDocument(), stored)
        stored.remove("progress")
        mongo.getCollection("player_states").insertOne(stored)

        assertThat(states.findById(uuid)).isEqualTo(playerStateOf(uuid = uuid).copy(progress = null))
    }

    @Test
    fun `an empty progress stays empty`() {
        val state = playerStateOf(uuid = UUID.randomUUID()).copy(progress = SectorPlayerProgress())
        states.save(state)

        assertThat(states.findById(state.uuid)).isEqualTo(state)
    }

    @Test
    fun `an unknown player has no state`() {
        assertThat(states.findById(UUID.randomUUID())).isNull()
    }

    @Test
    fun `a document stored with the removed client version still loads`() {
        val state = playerStateOf(uuid = UUID.randomUUID())
        states.save(state)
        val query = Query(Criteria.where("_id").`is`(state.uuid))
        val oldField = Update().set("clientVersion", "1.21.4")
        assertThat(mongo.updateFirst(query, oldField, PlayerStateDocument::class.java).modifiedCount).isEqualTo(1L)

        assertThat(states.findById(state.uuid)).isEqualTo(state)
    }

    @Test
    fun `a failing store is reported as a storage failure`() {
        val down = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(StateMongoRepository::class.java)) { _, _, _ ->
            throw DataAccessResourceFailureException("mongo is down")
        } as StateMongoRepository
        val repository = StateRepositoryImpl(down)

        assertThatThrownBy { repository.findById(UUID.randomUUID()) }
            .isInstanceOf(StateStorageException::class.java)
            .hasCauseInstanceOf(DataAccessResourceFailureException::class.java)
        assertThatThrownBy { repository.save(playerStateOf(uuid = UUID.randomUUID())) }
            .isInstanceOf(StateStorageException::class.java)
    }

    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val mongo = MongoDBContainer("mongo:8")
    }
}
