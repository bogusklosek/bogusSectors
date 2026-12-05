package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType

internal fun sectorOf(id: String): SectorDescriptor =
    SectorDescriptor(
        id = SectorId(id),
        name = id,
        type = SectorType.WORLD,
        world = WorldType.OVERWORLD,
        bounds = SectorBounds(minX = 0, minZ = 0, maxX = 100, maxZ = 100),
        borderTriggerDistance = 3.0,
        spawn = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
        maxPlayers = 50,
    )
