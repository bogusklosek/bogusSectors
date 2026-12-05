package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Request
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("players.state.save.request")
data class PlayerStateSaveRequest(val state: PlayerState) : Request<PlayerStateSaveResponse>

@Serializable
@SerialName("players.state.save.response")
data class PlayerStateSaveResponse(val saved: Boolean)
