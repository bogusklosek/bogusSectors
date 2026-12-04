package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Request
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("sectors.list.request")
data object SectorListRequest : Request<SectorListResponse>

@Serializable
@SerialName("sectors.list.response")
data class SectorListResponse(
    val sectors: List<SectorInfo>,
)
