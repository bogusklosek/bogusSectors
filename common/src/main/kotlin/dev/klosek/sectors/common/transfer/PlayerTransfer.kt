package dev.klosek.sectors.common.transfer

import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.serialization.TransferResultSerializer
import dev.klosek.sectors.common.types.BinaryData
import dev.klosek.sectors.common.types.BinaryUUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [cause] tells the backend how to find the target sector, and so which of [fromLocation], [toLocation] and the state's respawn point it uses. */
@Serializable
@SerialName("players.transfer.request")
data class PlayerTransferRequest(
    val uuid: BinaryUUID,
    val fromLocation: SectorLocation,
    val toLocation: SectorLocation,
    val state: PlayerState,
    val cause: TransferCause = TransferCause.MOVE,
    val entities: TransferEntities = TransferEntities(),
    /** The world of [toLocation] for [TransferCause.PLUGIN]; every other cause finds the world on its own. */
    val targetWorld: WorldType? = null,
    /** A plugin's action the target runs once the player joined it. */
    val arrivalAction: ArrivalAction? = null,
): Request<PlayerTransferResponse>

/** Why a player leaves their sector, which decides how the backend finds the target sector. */
enum class TransferCause {
    /** Walked, rode or teleported over a border: the sector holding [PlayerTransferRequest.toLocation], along the line from [PlayerTransferRequest.fromLocation]. */
    MOVE,
    /** Entered a nether portal at [PlayerTransferRequest.fromLocation]: that point scaled by 8 into the other of the overworld and the nether. */
    NETHER_PORTAL,
    /** Entered an end portal: into the End, its main island; out of the End, like [RESPAWN]. */
    END_PORTAL,
    /** Entered an End gateway: the sector holding [PlayerTransferRequest.toLocation], the gateway's exit. */
    END_GATEWAY,
    /** Respawned away from their respawn point: the sector holding it, else a spawn sector. Skips the transfer cooldown. */
    RESPAWN,
    /** Sent by another plugin through the API: the sector of [PlayerTransferRequest.targetWorld] holding [PlayerTransferRequest.toLocation]. */
    PLUGIN,
}

/** Entities that travel with the player, serialized by Paper: the [vehicle] they ride and the animals they lead. */
@Serializable
data class TransferEntities(
    val vehicle: BinaryData? = null,
    val leashed: List<BinaryData> = emptyList(),
)

/** A plugin's arrival action: the key the plugin registered it under and the payload it encoded. */
@Serializable
data class ArrivalAction(val key: String, val payload: BinaryData)

/** A position in a sector's own world; no world is sent, because every sector runs one world. */
@Serializable
data class SectorLocation(val x: Double, val y: Double, val z: Double, val yaw: Float, val pitch: Float)

@Serializable
@SerialName("players.transfer.response")
data class PlayerTransferResponse(
    val result: TransferResult
)

@Serializable(with = TransferResultSerializer::class)
sealed interface TransferResult {
    data object Accepted : TransferResult
    data class Cancelled(val reason: TransferCancelledReason): TransferResult
    data class Refused(val reason: TransferRefusedReason): TransferResult
}

enum class TransferRefusedReason {
    FULL,
    SECTOR_OFFLINE,
    UNKNOWN_SECTOR,
    TRANSFER_COOLDOWN,
    ALREADY_TRANSFERRING,
    ALREADY_IN_SECTOR,
    PLAYER_NOT_FOUND,
    PLAYER_OFFLINE,
    PROXY_OFFLINE,
}

enum class TransferCancelledReason {
    PLAYER_DIED,
    EVENT_CANCELLED
}