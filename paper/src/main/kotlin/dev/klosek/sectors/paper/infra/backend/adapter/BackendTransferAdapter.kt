package dev.klosek.sectors.paper.infra.backend.adapter

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.ClientState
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
        // shortcut: BackendClient fails a request before returning it only when it never sent it (not registered, overloaded,
        // too large), but a connection that drops between the send and this check looks the same; upgrade when the client
        // reports an unsent request with an exception of its own.
        if (response.isCompletedExceptionally) {
            return CompletableFuture.failedFuture(TransferNotSentException(playerId = state.uuid, cause = response.exceptionNow()))
        }
        return response.thenApply { it.result }
    }
}
