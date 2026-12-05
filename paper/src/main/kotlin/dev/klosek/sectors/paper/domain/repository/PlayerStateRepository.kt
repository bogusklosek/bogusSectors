package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.paper.domain.exception.PlayerStateTooLargeException
import java.util.concurrent.CompletableFuture

interface PlayerStateRepository {

    /**
     * Stores [state] on the backend. Completes with false when the backend refuses it because another sector owns the player.
     * Fails with [PlayerStateTooLargeException] when [state] can never be sent; any other failure is worth retrying.
     */
    fun save(state: PlayerState): CompletableFuture<Boolean>
}
