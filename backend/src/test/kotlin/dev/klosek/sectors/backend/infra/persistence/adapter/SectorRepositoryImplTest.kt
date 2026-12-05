package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class SectorRepositoryImplTest {
    private val repository = SectorRepositoryImpl()
    private val spawn = sectorOf("spawn")
    private val stats = SectorStats(onlinePlayers = 3, mspt = 20.0)

    @Test
    fun `save returns null when no sector had the id`() {
        assertThat(repository.save(RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 1)))).isNull()
    }

    @Test
    fun `save returns the sector displaced from another gateway under the same id`() {
        val old = RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 1))
        repository.save(old)

        val displaced = repository.save(RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 2)))

        assertThat(displaced).isSameAs(old)
    }

    @Test
    fun `displacing another gateway also drops that gateway's index`() {
        val old = FakeGateway(serial = 1)
        repository.save(RegisteredSector(descriptor = spawn, gateway = old))
        repository.save(RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 2)))

        assertThat(repository.findByGateway(old)).isNull()
        assertThat(repository.remove(old)).isFalse()
    }

    @Test
    fun `saving the same gateway under the same id returns null`() {
        val gateway = FakeGateway(serial = 1)
        repository.save(RegisteredSector(descriptor = spawn, gateway = gateway))

        assertThat(repository.save(RegisteredSector(descriptor = spawn, gateway = gateway, stats = stats))).isNull()
        assertThat(repository.findAll()).hasSize(1)
    }

    @Test
    fun `re-saving a gateway under a new id drops its earlier entry and returns null`() {
        val gateway = FakeGateway(serial = 1)
        repository.save(RegisteredSector(descriptor = spawn, gateway = gateway))
        val moved = RegisteredSector(descriptor = sectorOf("world"), gateway = gateway)

        assertThat(repository.save(moved)).isNull()
        assertThat(repository.findAll()).containsExactly(moved)
        assertThat(repository.findByGateway(gateway)).isSameAs(moved)
    }

    @Test
    fun `findByGateway returns the sector of that gateway only`() {
        val gateway = FakeGateway(serial = 1)
        val stored = RegisteredSector(descriptor = spawn, gateway = gateway)
        repository.save(stored)

        assertThat(repository.findByGateway(gateway)).isSameAs(stored)
        assertThat(repository.findByGateway(FakeGateway(serial = 2))).isNull()
    }

    @Test
    fun `findById returns the saved sector`() {
        val stored = RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 1))
        repository.save(stored)

        assertThat(repository.findById(spawn.id)).isSameAs(stored)
    }

    @Test
    fun `findById returns null for an unknown id`() {
        repository.save(RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 1)))

        assertThat(repository.findById(sectorOf("world").id)).isNull()
    }

    @Test
    fun `findById returns null after the sector is removed`() {
        val gateway = FakeGateway(serial = 1)
        repository.save(RegisteredSector(descriptor = spawn, gateway = gateway))
        repository.remove(gateway)

        assertThat(repository.findById(spawn.id)).isNull()
    }

    @Test
    fun `findById returns the sector that later took the same id`() {
        repository.save(RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 1)))
        val newest = RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 2))
        repository.save(newest)

        assertThat(repository.findById(spawn.id)).isSameAs(newest)
    }

    @Test
    fun `replace stores the update when expected is still the stored instance`() {
        val gateway = FakeGateway(serial = 1)
        val stored = RegisteredSector(descriptor = spawn, gateway = gateway)
        repository.save(stored)
        val updated = stored.heartbeat(stats = stats, nowNanos = 7L)

        assertThat(repository.replace(expected = stored, updated = updated)).isTrue()
        assertThat(repository.findByGateway(gateway)).isSameAs(updated)
    }

    @Test
    fun `replace fails for a stale expected instance even when it is equal by value`() {
        val gateway = FakeGateway(serial = 1)
        val stored = RegisteredSector(descriptor = spawn, gateway = gateway)
        repository.save(stored)
        val beat = stored.heartbeat(stats = stats, nowNanos = 7L)
        repository.replace(expected = stored, updated = beat)
        val equalCopy = stored.copy()

        assertThat(repository.replace(expected = equalCopy, updated = equalCopy.heartbeat(stats = stats, nowNanos = 8L))).isFalse()
        assertThat(repository.findByGateway(gateway)).isSameAs(beat)
    }

    @Test
    fun `replace rejects an update that changes the id or the gateway`() {
        val gateway = FakeGateway(serial = 1)
        val stored = RegisteredSector(descriptor = spawn, gateway = gateway)
        repository.save(stored)

        assertThatThrownBy { repository.replace(expected = stored, updated = stored.copy(descriptor = sectorOf("world"))) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { repository.replace(expected = stored, updated = stored.copy(gateway = FakeGateway(serial = 2))) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `replace cannot resurrect a removed sector`() {
        val gateway = FakeGateway(serial = 1)
        val stored = RegisteredSector(descriptor = spawn, gateway = gateway)
        repository.save(stored)
        repository.remove(gateway)

        assertThat(repository.replace(expected = stored, updated = stored.heartbeat(stats = stats, nowNanos = 1L))).isFalse()
        assertThat(repository.findAll()).isEmpty()
    }

    @Test
    fun `remove returns false for a gateway whose sector was replaced`() {
        val old = FakeGateway(serial = 1)
        val newest = RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 2))
        repository.save(RegisteredSector(descriptor = spawn, gateway = old))
        repository.save(newest)

        assertThat(repository.remove(old)).isFalse()
        assertThat(repository.findAll()).containsExactly(newest)
    }

    @Test
    fun `remove drops the sector once`() {
        val gateway = FakeGateway(serial = 1)
        repository.save(RegisteredSector(descriptor = spawn, gateway = gateway))

        assertThat(repository.remove(gateway)).isTrue()
        assertThat(repository.remove(gateway)).isFalse()
        assertThat(repository.findAll()).isEmpty()
    }

    @Test
    fun `findAll returns a copy that later saves do not change`() {
        repository.save(RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 1)))
        val snapshot = repository.findAll()

        repository.save(RegisteredSector(descriptor = sectorOf("world"), gateway = FakeGateway(serial = 2)))

        assertThat(snapshot).hasSize(1)
        assertThat(repository.findAll()).hasSize(2)
    }
}
