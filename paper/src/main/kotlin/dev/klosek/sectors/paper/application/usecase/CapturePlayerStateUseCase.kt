package dev.klosek.sectors.paper.application.usecase

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.paper.domain.repository.PlayerStateGateway
import java.util.UUID

class CapturePlayerStateUseCase(
    private val playerStateGateway: PlayerStateGateway,
) {

    operator fun invoke(playerId: UUID): PlayerState {
        return playerStateGateway.capture(playerId)
    }
}