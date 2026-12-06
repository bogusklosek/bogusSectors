package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.paper.domain.model.SectorAnomaly
import dev.klosek.sectors.paper.domain.model.SectorAnomalyType
import kotlin.test.Test
import kotlin.test.assertEquals

class SectorAnomalyDetectorTest {
    private val detector = SectorAnomalyDetector(msptThreshold = 45.0)

    @Test
    fun highMsptIsReportedOnceUntilTheSectorRecovers() {
        val lagging = sector(name = "East", mspt = 48.0)

        assertEquals(expected = listOf(SectorAnomaly(type = SectorAnomalyType.HIGH_MSPT, sector = lagging)), actual = detector.newAnomalies(listOf(lagging)))
        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(lagging)))
        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(sector(name = "East", mspt = 20.0))))
        assertEquals(expected = listOf(SectorAnomaly(type = SectorAnomalyType.HIGH_MSPT, sector = lagging)), actual = detector.newAnomalies(listOf(lagging)))
    }

    @Test
    fun fullSectorIsReportedWhenItFillsUp() {
        val full = sector(name = "East", status = SectorStatus.FULL)

        assertEquals(expected = listOf(SectorAnomaly(type = SectorAnomalyType.FULL, sector = full)), actual = detector.newAnomalies(listOf(full)))
        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(full)))
    }

    @Test
    fun sectorMissingFromOneListingIsNotReportedYet() {
        val east = sector(name = "East")
        val west = sector(name = "West")
        detector.newAnomalies(listOf(east, west))

        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(east)))
    }

    @Test
    fun sectorMissingFromTwoListingsIsReportedOfflineOnce() {
        val east = sector(name = "East")
        val west = sector(name = "West")
        detector.newAnomalies(listOf(east, west))
        detector.newAnomalies(listOf(east))

        assertEquals(expected = listOf(SectorAnomaly(type = SectorAnomalyType.OFFLINE, sector = west)), actual = detector.newAnomalies(listOf(east)))
        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(east)))
    }

    @Test
    fun sectorBackAfterOneMissedListingIsNotReportedOffline() {
        val east = sector(name = "East")
        val west = sector(name = "West")
        detector.newAnomalies(listOf(east, west))
        detector.newAnomalies(listOf(east))

        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(east, west)))
        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(east, west)))
        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(east)))
    }

    @Test
    fun firstCheckReportsNoSectorOffline() {
        assertEquals(expected = emptyList(), actual = detector.newAnomalies(listOf(sector(name = "East"))))
    }

    private fun sector(name: String, mspt: Double = 10.0, status: SectorStatus = SectorStatus.ONLINE): SectorInfo =
        SectorInfo(
            id = name.lowercase(),
            name = name,
            type = SectorType.WORLD,
            world = WorldType.OVERWORLD,
            bounds = SectorBounds(minX = 0, minZ = 0, maxX = 150, maxZ = 150),
            spawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
            status = status,
            onlinePlayers = 0,
            maxPlayers = 100,
            mspt = mspt,
        )
}
