package dev.klosek.sectors.paper.infra.backend.adapter

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.PlayerStateSaveRequest
import dev.klosek.sectors.paper.domain.exception.PlayerStateTooLargeException
import dev.klosek.sectors.paper.domain.repository.PlayerStateRepository
import java.util.concurrent.CompletableFuture

class BackendPlayerStateAdapter(
    private val client: BackendClient,
) : PlayerStateRepository {

    override fun save(state: PlayerState): CompletableFuture<Boolean> {
        val response = client.request(PlayerStateSaveRequest(state))
        // The connection refuses a payload over the frame limit with IllegalArgumentException before it sends anything.
        val failure = if (response.isCompletedExceptionally) response.exceptionNow() else null
        if (failure is IllegalArgumentException) {
            return CompletableFuture.failedFuture(PlayerStateTooLargeException(playerId = state.uuid, cause = failure))
        }
        return response.thenApply { it.saved }
    }
}
