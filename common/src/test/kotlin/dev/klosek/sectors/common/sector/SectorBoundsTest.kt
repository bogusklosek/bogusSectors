package dev.klosek.sectors.common.sector

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SectorBoundsTest {

    @Test
    fun sidesExactlyTwiceTheArrivalInsetFit() {
        // A trigger distance of 7 keeps 8 blocks on each side, so 16 blocks is the least that fits.
        val bounds = SectorBounds(minX = 0, minZ = 0, maxX = 15, maxZ = 15)

        assertTrue(bounds.fitsArrivalInsets(borderTriggerDistance = 7.0))
    }

    @Test
    fun aSideOneBlockShortDoesNotFit() {
        assertFalse(SectorBounds(minX = 0, minZ = 0, maxX = 14, maxZ = 15).fitsArrivalInsets(borderTriggerDistance = 7.0))
        assertFalse(SectorBounds(minX = 0, minZ = 0, maxX = 15, maxZ = 14).fitsArrivalInsets(borderTriggerDistance = 7.0))
    }

    @Test
    fun fractionalDistanceCountsToTheExactBlock() {
        // 4.5 + 1.0 = 5.5 blocks per side, so 11 blocks fit and 10 do not.
        assertTrue(SectorBounds(minX = 0, minZ = 0, maxX = 10, maxZ = 10).fitsArrivalInsets(borderTriggerDistance = 4.5))
        assertFalse(SectorBounds(minX = 0, minZ = 0, maxX = 9, maxZ = 10).fitsArrivalInsets(borderTriggerDistance = 4.5))
    }
}
