package dev.klosek.sectors.backend.domain.service

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.transfer.SectorLocation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

// 100-block sectors with a 3-block trigger zone, so arrivals land 4 blocks inside:
// a (0, 0)   b (100, 0)   e (200, 0)
// c (0, 100) d (100, 100)
class TransferDestinationResolverTest {
    private val sectors = FakeSectorRepository()
    private val resolver = TransferDestinationResolver(sectors)
    private val a = register(id = "a", minX = 0, minZ = 0)

    init {
        register(id = "b", minX = 100, minZ = 0)
        register(id = "c", minX = 0, minZ = 100)
        register(id = "d", minX = 100, minZ = 100)
        register(id = "e", minX = 200, minZ = 0)
    }

    @Test
    fun `a step into the trigger zone lands just past the neighbour's trigger zone`() {
        val destination = resolver.resolve(source = a, from = at(x = 96.5, z = 50.5), to = at(x = 97.0, z = 50.5))

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("b")
        assertThat(destination?.location).isEqualTo(at(x = 104.0, z = 50.5))
    }

    @Test
    fun `the border ahead decides, not the nearest one`() {
        val destination = resolver.resolve(source = a, from = at(x = 97.0, z = 90.0), to = at(x = 97.0, z = 90.5))

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("c")
    }

    @Test
    fun `a line through a corner goes on into the diagonal sector`() {
        val destination = resolver.resolve(source = a, from = at(x = 98.0, z = 98.0), to = at(x = 98.5, z = 98.5))

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("d")
        assertThat(destination?.location).isEqualTo(at(x = 104.0, z = 104.0))
    }

    @Test
    fun `a far target is reached across the sectors in between`() {
        val destination = resolver.resolve(source = a, from = at(x = 50.0, z = 50.0), to = at(x = 250.5, z = 20.5))

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("e")
        assertThat(destination?.location).isEqualTo(at(x = 250.5, z = 20.5))
    }

    @Test
    fun `a target past the last sector has no destination`() {
        assertThat(resolver.resolve(source = a, from = at(x = 50.0, z = 50.0), to = at(x = 350.0, z = 50.0))).isNull()
    }

    @Test
    fun `no horizontal movement has no destination`() {
        assertThat(resolver.resolve(source = a, from = at(x = 97.0, z = 50.0), to = at(x = 97.0, z = 50.0))).isNull()
    }

    private fun at(x: Double, z: Double): SectorLocation = SectorLocation(x = x, y = 64.0, z = z, yaw = 0.0f, pitch = 0.0f)

    private fun register(id: String, minX: Int, minZ: Int): SectorDescriptor {
        val descriptor = sectorOf(id).copy(bounds = SectorBounds(minX = minX, minZ = minZ, maxX = minX + 99, maxZ = minZ + 99))
        sectors.save(RegisteredSector(descriptor = descriptor, gateway = FakeGateway(serial = sectors.findAll().size)))
        return descriptor
    }
}
