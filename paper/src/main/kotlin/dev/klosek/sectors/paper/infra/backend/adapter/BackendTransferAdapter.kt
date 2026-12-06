package dev.klosek.sectors.paper.infra.backend.adapter

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.ClientState
import dev.klosek.sectors.common.connection.OverloadedException
import dev.klosek.sectors.common.connection.RequestNotSentException
import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.PlayerTransferRequest
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import dev.klosek.sectors.paper.domain.repository.TransferGateway
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import kotlinx.serialization.SerializationException

class BackendTransferAdapter(
    private val client: BackendClient,
) : TransferGateway {

    override val isAvailable: Boolean
        get() = client.state == ClientState.REGISTERED

    override fun transfer(
        state: PlayerState,
        from: SectorLocation,
        to: SectorLocation,
        cause: TransferCause,
        entities: TransferEntities,
        targetWorld: WorldType?,
        arrivalAction: ArrivalAction?,
    ): CompletableFuture<TransferResult> {
        val response = client.request(
            PlayerTransferRequest(
                uuid = state.uuid,
                fromLocation = from,
                toLocation = to,
                state = state,
                cause = cause,
                entities = entities,
                targetWorld = targetWorld,
                arrivalAction = arrivalAction,
            ),
        )
        return response.thenApply { it.result }.exceptionallyCompose { failure ->
            val cause = (failure as? CompletionException)?.cause ?: failure
            if (isNotSent(cause)) {
                CompletableFuture.failedFuture(TransferNotSentException(playerId = state.uuid, cause = cause))
            } else {
                CompletableFuture.failedFuture(failure)
            }
        }
    }

    private fun isNotSent(cause: Throwable): Boolean = when (cause) {
        is RequestNotSentException, is OverloadedException -> true
        // A response that does not decode is an IllegalArgumentException too, but the backend already handled that request.
        is SerializationException -> false
        is IllegalArgumentException -> true
        else -> false
    }
}
