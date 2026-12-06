package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.types.BinaryData
import dev.klosek.sectors.common.types.BinaryUUID
import kotlinx.serialization.Serializable

@Serializable
data class PlayerState(
    val uuid: BinaryUUID,
    val lastSector: String,

    val name: String,

    val inventoryData: BinaryData,
    val enderChestData: BinaryData,
    val heldSlot: Int,

    val effects: List<SectorPlayerEffect>,
    val attributes: Map<String, Double>,
    val itemCooldowns: List<SectorPlayerItemCooldown>,

    val health: SectorPlayerHealth,
    val hunger: SectorPlayerHunger,
    val air: SectorPlayerAir,
    val experience: SectorPlayerExperience,
    val movement: SectorPlayerMovement,

    val gameMode: SectorPlayerGameMode,
    val fireTicks: Int,
    val freezeTicks: Int,
    val respawnPoint: SectorRespawnPoint? = null,
    val seenCredits: Boolean = false,
    /** Data other plugins attach to the player, by namespaced key; the network stores and carries it without reading it. */
    val extensions: Map<String, BinaryData> = emptyMap(),
    /** Null for a state saved before progress was synced; applying it then keeps the player's progress on this sector. */
    val progress: SectorPlayerProgress? = null,
)

@Serializable
data class SectorPlayerHealth(
    val current: Double,
    val absorption: Double,
    val noDamageTicks: Int,
    val maximumNoDamageTicks: Int,
    val lastDamage: Double,
)

@Serializable
data class SectorPlayerHunger(
    val foodLevel: Int,
    val saturation: Float,
    val exhaustion: Float,
)

@Serializable
data class SectorPlayerAir(
    val remaining: Int,
    val maximum: Int,
)

@Serializable
data class SectorPlayerExperience(
    val level: Int,
    val progress: Float,
    val totalExperience: Int,
)

@Serializable
data class SectorPlayerMovement(
    val allowFlight: Boolean,
    val flying: Boolean,
    val gliding: Boolean,

    val flySpeed: Float,
    val walkSpeed: Float,

    val fallDistance: Float,
    val velocity: SectorPlayerVelocity,
)

@Serializable
data class SectorPlayerVelocity(
    val x: Double,
    val y: Double,
    val z: Double,
)

@Serializable
data class SectorPlayerItemCooldown(
    val type: String,
    val remainingTicks: Int,
)

@Serializable
data class SectorPlayerEffect(
    val type: String,
    val duration: Int,
    val amplifier: Int,
    val ambient: Boolean,
    val particles: Boolean,
    val icon: Boolean,
)

@Serializable
data class SectorPlayerProgress(
    val advancements: List<SectorPlayerAdvancement> = emptyList(),
    val statistics: List<SectorPlayerStatistic> = emptyList(),
)

/** The criteria of one advancement that a player has been awarded; [key] is the namespaced key of the advancement. */
@Serializable
data class SectorPlayerAdvancement(
    val key: String,
    val awardedCriteria: List<String>,
)

/** A non-zero statistic; [qualifier] is the namespaced key of the block, item or entity type of a statistic that needs one. */
@Serializable
data class SectorPlayerStatistic(
    val statistic: String,
    val qualifier: String? = null,
    val value: Int,
)

/** A respawn point; the sector holding it is the one of [world] whose bounds contain [x] and [z]. */
@Serializable
data class SectorRespawnPoint(
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float,
    val world: WorldType,
)

enum class SectorPlayerGameMode {
    SURVIVAL,
    CREATIVE,
    ADVENTURE,
    SPECTATOR,
}