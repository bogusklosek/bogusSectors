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
    val tps: Double,
)

enum class SectorType {
    SPAWN, WORLD
}

enum class WorldType {
    OVERWORLD, NETHER, THE_END
}

enum class SectorStatus {
    ONLINE, FULL, STARTING, OFFLINE
}

@Serializable
data class SectorBounds(
    val minX: Int,
    val minZ: Int,
    val maxX: Int,
    val maxZ: Int
)

@Serializable
data class SpawnPoint(
    val x: Int,
    val y: Int,
    val z: Int,
    val yaw: Int,
    val pitch: Int
)