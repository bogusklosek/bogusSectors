package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.paper.domain.model.SectorAnomaly
import dev.klosek.sectors.paper.domain.model.SectorAnomalyType

/** Finds the sector anomalies that started since the previous check, so each one is reported once. Not thread-safe. */
class SectorAnomalyDetector(
    private val msptThreshold: Double,
) {
    private var lastSectors: List<SectorInfo> = emptyList()
    // Missing from the last listing only: a sector that re-registers is back in the next listing, so it is not offline yet.
    private var missedOnce: List<SectorInfo> = emptyList()
    private var ongoing: Set<Pair<String, SectorAnomalyType>> = emptySet()

    fun newAnomalies(sectors: List<SectorInfo>): List<SectorAnomaly> {
        val listedIds = sectors.mapTo(HashSet()) { it.id }
        // The backend lists only active sectors, so a sector that went offline is one missing from the list.
        val vanished = missedOnce.filter { it.id !in listedIds }.map { SectorAnomaly(type = SectorAnomalyType.OFFLINE, sector = it) }
        missedOnce = lastSectors.filter { it.id !in listedIds }
        val current = sectors.flatMap(::anomaliesOf)
        val started = current.filter { it.key() !in ongoing }
        lastSectors = sectors
        ongoing = current.mapTo(HashSet()) { it.key() }
        return vanished + started
    }

    private fun anomaliesOf(sector: SectorInfo): List<SectorAnomaly> =
        buildList {
            if (sector.mspt >= msptThreshold) add(SectorAnomaly(type = SectorAnomalyType.HIGH_MSPT, sector = sector))
            if (sector.status == SectorStatus.FULL) add(SectorAnomaly(type = SectorAnomalyType.FULL, sector = sector))
        }
}

private fun SectorAnomaly.key(): Pair<String, SectorAnomalyType> = sector.id to type
