package dev.klosek.sectors.paper.infra.paper.adapter

import dev.klosek.sectors.common.sector.SectorRespawnPoint
import java.util.UUID

/** The respawn point of a player whose bed is on another sector, which this world cannot hold. Server thread only. */
class RemoteRespawnPoints {
    private val points = HashMap<UUID, SectorRespawnPoint>()

    fun get(playerId: UUID): SectorRespawnPoint? = points[playerId]

    fun set(playerId: UUID, point: SectorRespawnPoint?): Unit {
        if (point == null) forget(playerId) else points[playerId] = point
    }

    fun forget(playerId: UUID): Unit {
        points.remove(playerId)
    }
}
