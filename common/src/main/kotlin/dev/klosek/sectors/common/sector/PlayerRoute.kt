package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.types.BinaryUUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("players.route.request")
data class PlayerRouteRequest(val uuid: BinaryUUID) : Request<PlayerRouteResponse>

/** [sector] is the sector the player joins first; null when no sector can take them. */
@Serializable
@SerialName("players.route.response")
data class PlayerRouteResponse(val sector: String? = null)
