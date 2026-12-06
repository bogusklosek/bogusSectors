package dev.klosek.sectors.backend.infra.persistence.document

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.UUID

// Plain class: a data class would compare the ByteArray fields by reference.
@Document("player_states")
class PlayerStateDocument(
    @Id val id: UUID,
    val lastSector: String,
    val name: String,
    val inventoryData: ByteArray,
    val enderChestData: ByteArray,
    val heldSlot: Int,
    val effects: List<EffectDocument>,
    val attributes: List<AttributeDocument>,
    val itemCooldowns: List<ItemCooldownDocument>,
    val health: HealthDocument,
    val hunger: HungerDocument,
    val air: AirDocument,
    val experience: ExperienceDocument,
    val movement: MovementDocument,
    val gameMode: String,
    val fireTicks: Int,
    val freezeTicks: Int,
    val respawnPoint: RespawnPointDocument?,
    val seenCredits: Boolean?,
    val extensions: List<ExtensionDocument>?,
    val progress: ProgressDocument?,
)

data class EffectDocument(
    val type: String,
    val duration: Int,
    val amplifier: Int,
    val ambient: Boolean,
    val particles: Boolean,
    val icon: Boolean,
)

data class AttributeDocument(val key: String, val value: Double)

// Plain class for the same reason as PlayerStateDocument. A list, not a map, because Mongo field names cannot hold every key.
class ExtensionDocument(val key: String, val data: ByteArray)

data class ProgressDocument(val advancements: List<AdvancementDocument>, val statistics: List<StatisticDocument>)

data class AdvancementDocument(val key: String, val awardedCriteria: List<String>)

data class StatisticDocument(val statistic: String, val qualifier: String?, val value: Int)

data class ItemCooldownDocument(val type: String, val remainingTicks: Int)

data class HealthDocument(
    val current: Double,
    val absorption: Double,
    val noDamageTicks: Int,
    val maximumNoDamageTicks: Int,
    val lastDamage: Double,
)

data class HungerDocument(val foodLevel: Int, val saturation: Float, val exhaustion: Float)

data class AirDocument(val remaining: Int, val maximum: Int)

data class ExperienceDocument(val level: Int, val progress: Float, val totalExperience: Int)

data class MovementDocument(
    val allowFlight: Boolean,
    val flying: Boolean,
    val gliding: Boolean,
    val flySpeed: Float,
    val walkSpeed: Float,
    val fallDistance: Float,
    val velocity: VelocityDocument,
)

data class VelocityDocument(val x: Double, val y: Double, val z: Double)

data class RespawnPointDocument(val x: Double, val y: Double, val z: Double, val yaw: Float, val world: String?)
