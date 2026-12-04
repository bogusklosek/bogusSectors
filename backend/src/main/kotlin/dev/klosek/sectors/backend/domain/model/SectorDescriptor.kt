package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType

data class SectorDescriptor(
    val id: SectorId,
    val name: String,
    val type: SectorType,
    val world: WorldType,
    val bounds: SectorBounds,
    val spawn: SpawnPoint,
    val maxPlayers: Int,
)
