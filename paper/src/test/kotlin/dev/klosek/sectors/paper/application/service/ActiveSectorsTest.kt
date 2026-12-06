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

class ActiveSectorsTest {
    private val east = sector(name = "East", world = WorldType.OVERWORLD, minX = 76)
    private val netherEast = sector(name = "Nether East", world = WorldType.NETHER, minX = 76)
    private val directory = FakeDirectory()
    private val sectors = ActiveSectors(directory = directory, world = WorldType.OVERWORLD)

    @Test
    fun namesTheSectorOfThisWorldContainingTheBlock() {
        directory.next = CompletableFuture.completedFuture(listOf(netherEast, east))
        sectors.refresh().join()

        assertEquals(expected = "East", actual = sectors.nameAt(blockX = 76, blockZ = 10))
        assertNull(sectors.nameAt(blockX = 75, blockZ = 10))
    }

    @Test
    fun failedRefreshKeepsTheLastKnownSectors() {
        directory.next = CompletableFuture.completedFuture(listOf(east))
        sectors.refresh().join()
        directory.next = CompletableFuture.failedFuture(IllegalStateException("backend down"))
        sectors.refresh()

        assertEquals(expected = "East", actual = sectors.nameAt(blockX = 100, blockZ = 0))
    }

    @Test
    fun hasSectorAtSeesOnlySectorsOfThisWorld() {
        directory.next = CompletableFuture.completedFuture(listOf(netherEast))
        sectors.refresh().join()
        assertFalse(sectors.hasSectorAt(blockX = 76, blockZ = 10))

        directory.next = CompletableFuture.completedFuture(listOf(netherEast, east))
        sectors.refresh().join()

        assertTrue(sectors.hasSectorAt(blockX = 76, blockZ = 10))
        assertFalse(sectors.hasSectorAt(blockX = 75, blockZ = 10))
    }

    @Test
    fun findsTheSectorOfAnyWorldContainingTheBlock() {
        directory.next = CompletableFuture.completedFuture(listOf(east, netherEast))
        sectors.refresh().join()

        assertEquals(expected = netherEast, actual = sectors.sectorAt(world = WorldType.NETHER, blockX = 76, blockZ = 10))
        assertNull(sectors.sectorAt(world = WorldType.THE_END, blockX = 76, blockZ = 10))
        assertEquals(expected = listOf(east, netherEast), actual = sectors.all())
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
