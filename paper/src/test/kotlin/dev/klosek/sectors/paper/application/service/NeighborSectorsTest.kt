package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.paper.domain.repository.SectorDirectoryGateway
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NeighborSectorsTest {
    private val east = sector(name = "East", world = WorldType.OVERWORLD, minX = 76)
    private val netherEast = sector(name = "Nether East", world = WorldType.NETHER, minX = 76)
    private val directory = FakeDirectory()
    private val neighbors = NeighborSectors(directory = directory, world = WorldType.OVERWORLD)

    @Test
    fun namesTheSectorOfThisWorldContainingTheBlock() {
        directory.next = CompletableFuture.completedFuture(listOf(netherEast, east))
        neighbors.refresh().join()

        assertEquals(expected = "East", actual = neighbors.nameAt(blockX = 76, blockZ = 10))
        assertNull(neighbors.nameAt(blockX = 75, blockZ = 10))
    }

    @Test
    fun failedRefreshKeepsTheLastKnownSectors() {
        directory.next = CompletableFuture.completedFuture(listOf(east))
        neighbors.refresh().join()
        directory.next = CompletableFuture.failedFuture(IllegalStateException("backend down"))
        neighbors.refresh()

        assertEquals(expected = "East", actual = neighbors.nameAt(blockX = 100, blockZ = 0))
    }

    @Test
    fun hasSectorAtSeesOnlySectorsOfThisWorld() {
        directory.next = CompletableFuture.completedFuture(listOf(netherEast))
        neighbors.refresh().join()
        assertFalse(neighbors.hasSectorAt(blockX = 76, blockZ = 10))

        directory.next = CompletableFuture.completedFuture(listOf(netherEast, east))
        neighbors.refresh().join()

        assertTrue(neighbors.hasSectorAt(blockX = 76, blockZ = 10))
        assertFalse(neighbors.hasSectorAt(blockX = 75, blockZ = 10))
    }

    private class FakeDirectory : SectorDirectoryGateway {
        var next: CompletableFuture<List<SectorInfo>> = CompletableFuture.completedFuture(emptyList())

        override fun activeSectors(): CompletableFuture<List<SectorInfo>> = next
    }

    private fun sector(name: String, world: WorldType, minX: Int): SectorInfo =
        SectorInfo(
            id = name.lowercase(),
            name = name,
            type = SectorType.WORLD,
            world = world,
            bounds = SectorBounds(minX = minX, minZ = -75, maxX = minX + 150, maxZ = 75),
            spawnPoint = SpawnPoint(x = minX, y = 64, z = 0, yaw = 0, pitch = 0),
            status = SectorStatus.ONLINE,
            onlinePlayers = 0,
            maxPlayers = 100,
            mspt = 0.0,
        )
}
