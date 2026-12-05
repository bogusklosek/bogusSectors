package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.SectorLocation

// Arrivals land this far past the trigger zone, so the player's first step back does not send them straight back.
private const val ARRIVAL_MARGIN = 1.0

/** A player within [borderTriggerDistance] blocks of a border is transferred before reaching it. */
data class SectorDescriptor(
    val id: SectorId,
    val name: String,
    val type: SectorType,
    val world: WorldType,
    val bounds: SectorBounds,
    val borderTriggerDistance: Double,
    val spawn: SpawnPoint,
    val maxPlayers: Int,
) {
    private val arrivalInset = borderTriggerDistance + ARRIVAL_MARGIN

    init {
        require(borderTriggerDistance >= 0.0) { "sector ${id.value}: border trigger distance must not be negative, was $borderTriggerDistance" }
        require(bounds.maxX + 1 - bounds.minX >= 2 * arrivalInset && bounds.maxZ + 1 - bounds.minZ >= 2 * arrivalInset) {
            "sector ${id.value} is too small for its border trigger distance $borderTriggerDistance"
        }
        require(type != SectorType.SPAWN || world == WorldType.OVERWORLD) { "sector ${id.value}: a spawn sector must be in the overworld, was in $world" }
    }

    /** The point nearest to [location] outside this sector's trigger zone, so arriving there does not trigger another transfer. */
    fun arrivalPointFor(location: SectorLocation): SectorLocation =
        location.copy(
            x = location.x.coerceIn(minimumValue = bounds.minX + arrivalInset, maximumValue = bounds.maxX + 1 - arrivalInset),
            z = location.z.coerceIn(minimumValue = bounds.minZ + arrivalInset, maximumValue = bounds.maxZ + 1 - arrivalInset),
        )
}
