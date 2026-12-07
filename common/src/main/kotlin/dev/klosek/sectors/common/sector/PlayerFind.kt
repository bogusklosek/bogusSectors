package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.types.BinaryUUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Sector -> backend -> proxy: only the proxy knows the server of every online player. */
@Serializable
@SerialName("players.find.by-id.request")
data class PlayerFindByIdRequest(val uuid: BinaryUUID) : Request<PlayerFindResponse>

/** As [PlayerFindByIdRequest], by name, ignoring case. */
@Serializable
@SerialName("players.find.by-name.request")
data class PlayerFindByNameRequest(val name: String) : Request<PlayerFindResponse>

/** [player] is null when the player is on no sector. */
@Serializable
@SerialName("players.find.response")
data class PlayerFindResponse(val player: OnlinePlayer? = null)

@Serializable
data class OnlinePlayer(
    val uuid: BinaryUUID,
    val name: String,
    val sector: String,
)
