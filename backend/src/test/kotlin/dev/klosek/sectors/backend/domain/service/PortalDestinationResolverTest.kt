package dev.klosek.sectors.backend.domain.service

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorRespawnPoint
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.SectorLocation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PortalDestinationResolverTest {
    private val sectors = FakeSectorRepository()
    private val resolver = PortalDestinationResolver(sectors = sectors, spawns = SpawnSectorSelector(sectors = sectors))
    private val wide = SectorBounds(minX = 0, minZ = -100, maxX = 200, maxZ = 100)

    @Test
    fun `an overworld portal lands in the nether sector holding the point scaled by 1 over 8`() {
        val overworld = register(id = "overworld", world = WorldType.OVERWORLD)
        register(id = "nether", world = WorldType.NETHER)
        val from = at(x = 800.0, z = -160.0)

        val destination = resolver.netherPortal(source = overworld, from = from)

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("nether")
        assertThat(destination?.location).isEqualTo(from.copy(x = 100.0, z = -20.0))
    }

    @Test
    fun `a nether portal lands in the overworld sector holding the point scaled by 8`() {
        val nether = register(id = "nether", world = WorldType.NETHER)
        register(id = "overworld", world = WorldType.OVERWORLD)

        val destination = resolver.netherPortal(source = nether, from = at(x = 10.0, z = 10.0))

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("overworld")
        assertThat(destination?.location).isEqualTo(at(x = 80.0, z = 80.0))
    }

    @Test
    fun `a nether portal from the end has no destination`() {
        val end = register(id = "end", world = WorldType.THE_END)

        assertThat(resolver.netherPortal(source = end, from = at(x = 10.0, z = 10.0))).isNull()
    }

    @Test
    fun `an overworld end portal lands on the main island of the end`() {
        val overworld = register(id = "overworld", world = WorldType.OVERWORLD)
        register(id = "end", world = WorldType.THE_END)

        val destination = resolver.endPortal(source = overworld, respawnPoint = null)

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("end")
        assertThat(destination?.location).isEqualTo(SectorLocation(x = 100.5, y = 49.0, z = 0.5, yaw = 90.0f, pitch = 0.0f))
    }

    @Test
    fun `leaving the end without a respawn point lands on the least loaded spawn sector`() {
        val end = register(id = "end", world = WorldType.THE_END)
        register(
            id = "spawn",
            world = WorldType.OVERWORLD,
            type = SectorType.SPAWN,
            spawn = SpawnPoint(x = 10, y = 70, z = -4, yaw = 90, pitch = 0),
        )

        val destination = resolver.endPortal(source = end, respawnPoint = null)

        assertThat(destination?.sector?.descriptor?.id?.value).isEqualTo("spawn")
        assertThat(destination?.location).isEqualTo(SectorLocation(x = 10.5, y = 70.0, z = -3.5, yaw = 90.0f, pitch = 0.0f))
    }

    @Test
    fun `a respawn point in the nether lands in the nether sector holding it`() {
        val overworld = register(id = "overworld", world = WorldType.OVERWORLD)
        register(id = "nether", world = WorldType.NETHER)
        val point = SectorRespawnPoint(x = 50.0, y = 64.0, z = 50.0, yaw = 0.0f, world = WorldType.NETHER)

        assertThat(resolver.respawn(source = overworld, respawnPoint = point)?.sector?.descriptor?.id?.value).isEqualTo("nether")
    }

    @Test
    fun `a respawn point inside the source sector sends the player to a spawn sector`() {
        val overworld = register(id = "overworld", world = WorldType.OVERWORLD)
        register(
            id = "spawn",
            world = WorldType.OVERWORLD,
            type = SectorType.SPAWN,
            bounds = SectorBounds(minX = 300, minZ = -100, maxX = 400, maxZ = 100),
        )
        val point = SectorRespawnPoint(x = 50.0, y = 64.0, z = 50.0, yaw = 0.0f, world = WorldType.OVERWORLD)

        assertThat(resolver.respawn(source = overworld, respawnPoint = point)?.sector?.descriptor?.id?.value).isEqualTo("spawn")
    }

    @Test
    fun `a respawn without a point and without an online spawn sector has no destination`() {
        val overworld = register(id = "overworld", world = WorldType.OVERWORLD)

        assertThat(resolver.respawn(source = overworld, respawnPoint = null)).isNull()
    }

    private fun at(x: Double, z: Double): SectorLocation = SectorLocation(x = x, y = 64.0, z = z, yaw = 0.0f, pitch = 0.0f)

    private fun register(
        id: String,
        world: WorldType,
        type: SectorType = SectorType.WORLD,
        bounds: SectorBounds = wide,
        spawn: SpawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
    ): SectorDescriptor {
        val descriptor = sectorOf(id).copy(world = world, type = type, bounds = bounds, spawn = spawn)
        sectors.save(
            RegisteredSector(
                descriptor = descriptor,
                gateway = FakeGateway(serial = sectors.findAll().size),
                stats = SectorStats(onlinePlayers = 0, mspt = 5.0),
            ),
        )
        return descriptor
    }
}
