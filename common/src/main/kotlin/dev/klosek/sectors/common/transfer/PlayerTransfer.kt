package dev.klosek.sectors.common.transfer

import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.serialization.TransferResultSerializer
import dev.klosek.sectors.common.types.BinaryData
import dev.klosek.sectors.common.types.BinaryUUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [toLocation] is where the player is heading (the move's or teleport's destination); the backend picks the target sector from it.
 * A [respawn] transfer carries a player who just respawned to their respawn point in another sector, so the transfer cooldown does not stop it.
 */
@Serializable
@SerialName("players.transfer.request")
data class PlayerTransferRequest(
    val uuid: BinaryUUID,
    val fromLocation: SectorLocation,
    val toLocation: SectorLocation,
    val state: PlayerState,
    val respawn: Boolean = false,
    val entities: TransferEntities = TransferEntities(),
): Request<PlayerTransferResponse>

/** Entities that travel with the player, serialized by Paper: the [vehicle] they ride and the animals they lead. */
@Serializable
data class TransferEntities(
    val vehicle: BinaryData? = null,
    val leashed: List<BinaryData> = emptyList(),
)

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