package dev.klosek.sectors.paper.domain.model

import dev.klosek.sectors.common.sector.SectorBounds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BorderTriggerZoneTest {
    // Edges at x/z = -75 and 76, so the bands start at -68 and 69.
    private val zone = BorderTriggerZone(bounds = SectorBounds(minX = -75, minZ = -75, maxX = 75, maxZ = 75), distance = 7.0)

    @Test
    fun moveTowardAnEdgeInsideItsBandSteps() {
        assertEquals(expected = 1, actual = zone.stepX(from = 68.9, to = 69.0))
        assertEquals(expected = -1, actual = zone.stepX(from = -67.5, to = -68.0))
        assertEquals(expected = 1, actual = zone.stepZ(from = 70.0, to = 70.3))
        assertEquals(expected = -1, actual = zone.stepZ(from = -70.0, to = -70.3))
    }

    @Test
    fun moveOutsideTheBandsDoesNotStep() {
        assertEquals(expected = 0, actual = zone.stepX(from = 68.0, to = 68.9))
        assertEquals(expected = 0, actual = zone.stepZ(from = -67.0, to = -67.9))
    }

    @Test
    fun moveAwayFromTheEdgeOrStandingStillInsideTheBandDoesNotStep() {
        assertEquals(expected = 0, actual = zone.stepX(from = 72.0, to = 71.5))
        assertEquals(expected = 0, actual = zone.stepX(from = 72.0, to = 72.0))
        assertEquals(expected = 0, actual = zone.stepZ(from = -72.0, to = -71.5))
    }

    @Test
    fun nearestApproachPointsPastTheClosestEdge() {
        assertEquals(
            expected = BorderApproach(blocksLeft = 9.0, beyondX = 76, beyondZ = 0),
            actual = zone.nearestApproach(x = 60.0, z = 0.5, within = 20.0),
        )
        assertEquals(
            expected = BorderApproach(blocksLeft = 7.5, beyondX = -3, beyondZ = -76),
            actual = zone.nearestApproach(x = -2.5, z = -60.5, within = 20.0),
        )
    }

    @Test
    fun nearestApproachIsNullBeyondTheWarningDistance() {
        assertNull(zone.nearestApproach(x = 60.0, z = 0.0, within = 5.0))
        assertEquals(expected = 68.0, actual = zone.blocksToNearestBand(x = 0.0, z = 0.0))
    }

    @Test
    fun beyondPointsAtTheFirstBlockPastTheEdge() {
        assertEquals(expected = 76, actual = zone.beyondX(1))
        assertEquals(expected = -76, actual = zone.beyondX(-1))
        assertEquals(expected = 76, actual = zone.beyondZ(1))
        assertEquals(expected = -76, actual = zone.beyondZ(-1))
    }

    @Test
    fun negativeDistanceIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            BorderTriggerZone(bounds = SectorBounds(minX = 0, minZ = 0, maxX = 10, maxZ = 10), distance = -1.0)
        }
    }
}
