package dev.klosek.sectors.paper.domain.model

import dev.klosek.sectors.common.sector.SectorBounds
import kotlin.test.Test
import kotlin.test.assertEquals

class SectorBordersTest {

    @Test
    fun squareSectorShowsTheExactWorldBorderEverywhere() {
        val borders = SectorBorders(SectorBounds(minX = -250, minZ = -250, maxX = 249, maxZ = 249))

        assertEquals(expected = BorderSquare(centerX = 0.0, centerZ = 0.0, size = 500.0), actual = borders.worldBorder)
        assertEquals(expected = borders.worldBorder, actual = borders.borderAt(x = 245.0, z = -245.0))
    }

    @Test
    fun worldBorderIsFlushWithTheEdgeFacingSpawn() {
        // North edge z = 250 faces spawn, so the border spans z 250..5500 rather than 0..5250.
        val south = SectorBorders(SectorBounds(minX = -5000, minZ = 250, maxX = 249, maxZ = 4999))
        assertEquals(expected = BorderSquare(centerX = -2375.0, centerZ = 2875.0, size = 5250.0), actual = south.worldBorder)

        // East edge x = -250 faces spawn, so the border spans x -5500..-250.
        val west = SectorBorders(SectorBounds(minX = -5000, minZ = -5000, maxX = -251, maxZ = 249))
        assertEquals(expected = BorderSquare(centerX = -2875.0, centerZ = -2375.0, size = 5250.0), actual = west.worldBorder)
    }

    @Test
    fun playerNearTheOverhungEdgeSeesABorderFlushWithIt() {
        // The world border overhangs the south edge z = 5000; within 600 blocks of it the border spans z -250..5000.
        val borders = SectorBorders(SectorBounds(minX = -5000, minZ = 250, maxX = 249, maxZ = 4999))
        val flushWithSouth = BorderSquare(centerX = -2375.0, centerZ = 2375.0, size = 5250.0)

        assertEquals(expected = flushWithSouth, actual = borders.borderAt(x = 0.0, z = 4400.0))
        assertEquals(expected = flushWithSouth, actual = borders.borderAt(x = -4990.0, z = 4999.0))
        assertEquals(expected = borders.worldBorder, actual = borders.borderAt(x = 0.0, z = 4399.9))
        assertEquals(expected = borders.worldBorder, actual = borders.borderAt(x = 240.0, z = 260.0))
    }
}
