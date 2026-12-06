package dev.klosek.sectors.common.transfer

import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.types.BinaryUUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Backend -> proxy: connect the player to [sector]. */
@Serializable
@SerialName("proxy.move.request")
data class ProxyMovePlayerRequest(val uuid: BinaryUUID, val sector: String) : Request<ProxyMovePlayerResponse>

/** [refusedReason] is null when the player was moved. */
@Serializable
@SerialName("proxy.move.response")
data class ProxyMovePlayerResponse(val refusedReason: TransferRefusedReason? = null)
