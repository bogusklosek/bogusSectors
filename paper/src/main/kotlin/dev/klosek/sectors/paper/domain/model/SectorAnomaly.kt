package dev.klosek.sectors.paper.domain.model

import dev.klosek.sectors.common.sector.SectorInfo

/** [sector] is the sector as last listed; for [SectorAnomalyType.OFFLINE] that is before it went missing. */
data class SectorAnomaly(
    val type: SectorAnomalyType,
    val sector: SectorInfo,
)

enum class SectorAnomalyType { HIGH_MSPT, FULL, OFFLINE }
