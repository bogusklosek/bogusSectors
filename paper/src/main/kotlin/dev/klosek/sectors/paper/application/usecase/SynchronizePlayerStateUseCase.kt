package dev.klosek.sectors.paper.application.usecase

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.paper.domain.repository.PlayerStateGateway

class SynchronizePlayerStateUseCase(
    private val playerStateGateway: PlayerStateGateway,
) {

    operator fun invoke(state: PlayerState) {
        playerStateGateway.apply(state)
    }
}