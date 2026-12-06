package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.types.BinaryUUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("players.join.request")
data class PlayerJoinRequest(val uuid: BinaryUUID) : Request<PlayerJoinResponse>

/**
 * [accepted] is false while the player is transferring to another sector. [state] is null for a new player.
 * [targetLocation] and [entities] are set only when this join completes a transfer. [arrival] is the cause of the transfer that
 * brought the player here, null on a plain join, so the sector can place them.
 * [transferCooldownMillis] is how long the backend still refuses the player's transfers.
 * [fromSector] is the sector the player came from and [arrivalAction] the plugin action they brought, both set only with [arrival].
 */
@Serializable
@SerialName("players.join.response")
data class PlayerJoinResponse(
    val accepted: Boolean,
    val state: PlayerState? = null,
    val targetLocation: SectorLocation? = null,
    val transferCooldownMillis: Long = 0,
    val arrival: TransferCause? = null,
    val entities: TransferEntities = TransferEntities(),
    val fromSector: String? = null,
    val arrivalAction: ArrivalAction? = null,
)
