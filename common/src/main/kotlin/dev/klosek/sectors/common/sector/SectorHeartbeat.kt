package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Message
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("sectors.heartbeat")
data class SectorHeartbeat(
    val onlinePlayers: Int,
    val tps: Double,
) : Message
