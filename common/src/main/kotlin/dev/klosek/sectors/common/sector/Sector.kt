package dev.klosek.sectors.common.sector

import kotlinx.serialization.Serializable

@Serializable
data class SectorInfo(
    val id: String,
    val name: String,
    val type: SectorType,
    val world: WorldType,
    val bounds: SectorBounds,
    val spawnPoint: SpawnPoint,
    val status: SectorStatus,
    val onlinePlayers: Int,
    val maxPlayers: Int,
    val mspt: Double,
)

enum class SectorType {
    SPAWN, WORLD
}

enum class WorldType {
    OVERWORLD, NETHER, THE_END
}

enum class SectorStatus {
    ONLINE, FULL
}

/** Inclusive block coordinates: a sector's edges lie at [minX] and [maxX] + 1 (likewise for z). */
@Serializable
data class SectorBounds(
    val minX: Int,
    val minZ: Int,
    val maxX: Int,
    val maxZ: Int
) {
    fun contains(blockX: Int, blockZ: Int): Boolean = blockX in minX..maxX && blockZ in minZ..maxZ

    /** Whether both sides leave room for arrivals beyond the trigger zone of [borderTriggerDistance] on each side. */
    fun fitsArrivalInsets(borderTriggerDistance: Double): Boolean {
        val arrivalInset = borderTriggerDistance + ARRIVAL_MARGIN
        return maxX + 1 - minX >= 2 * arrivalInset && maxZ + 1 - minZ >= 2 * arrivalInset
    }

    companion object {
        // Arrivals land this far past the trigger zone, so the player's first step back does not send them straight back.
        const val ARRIVAL_MARGIN = 1.0
    }
}

@Serializable
data class SpawnPoint(
    val x: Int,
    val y: Int,
    val z: Int,
    val yaw: Int,
    val pitch: Int
)