package dev.klosek.sectors.common.registration

import dev.klosek.sectors.common.protocol.RegistrationResponse
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("sectors.register.request")
data class SectorRegisterRequest(
    val id: String,
    val name: String,
    val type: SectorType,
    val world: WorldType,
    val bounds: SectorBounds,
    val borderTriggerDistance: Double,
    val spawnPoint: SpawnPoint,
    val maxPlayers: Int,
) : Request<SectorRegisterResponse>

@Serializable
@SerialName("sectors.register.response")
data class SectorRegisterResponse(
    override val accepted: Boolean,
) : RegistrationResponse
