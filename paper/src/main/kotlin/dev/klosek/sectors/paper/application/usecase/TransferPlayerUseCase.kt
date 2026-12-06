package dev.klosek.sectors.paper.application.usecase

import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCancelledReason
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.paper.application.service.PlayerStateSaves
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import dev.klosek.sectors.paper.domain.exception.PlayerStateCaptureCancelledException
import dev.klosek.sectors.paper.domain.exception.PlayerStateException
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import dev.klosek.sectors.paper.domain.repository.DepartureGateway
import dev.klosek.sectors.paper.domain.repository.PlayerStateGateway
import dev.klosek.sectors.paper.domain.repository.TransferEntityGateway
import dev.klosek.sectors.paper.domain.repository.TransferGateway
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor

class TransferPlayerUseCase(
    private val playerStates: PlayerStateGateway,
    private val playerStateSaves: PlayerStateSaves,
    private val transfers: TransferGateway,
    private val transferEntities: TransferEntityGateway,
    private val transferringPlayers: TransferringPlayers,
    private val departures: DepartureGateway,
    private val serverThread: Executor,
) {

    /**
     * Captures the player's state, detaches the entities that travel with them and asks the backend to move them from [from]
     * toward [to]; [cause] tells the backend how to find the target sector, and [targetWorld] is the world of [to] for
     * [TransferCause.PLUGIN], and the target runs [arrivalAction] once the player joined it. Call it on the server thread; the
     * returned future completes there.
     *
     * The player counts as transferring from the capture on. A refusal or an unsent request releases them and puts the
     * entities back. An accepted transfer or an unknown outcome keeps them locked until they quit, because the proxy may move
     * them at any moment. While the backend is unreachable it fails with [TransferNotSentException] without capturing the
     * state. A departure or capture cancelled by an event listener completes with [TransferCancelledReason.EVENT_CANCELLED].
     *
     * @throws PlayerStateException when the state cannot be captured for another reason.
     */
    operator fun invoke(
        playerId: UUID,
        from: SectorLocation,
        to: SectorLocation,
        cause: TransferCause = TransferCause.MOVE,
        targetWorld: WorldType? = null,
        arrivalAction: ArrivalAction? = null,
    ): CompletableFuture<TransferResult> {
        // A save still on its way could reach the backend after the transfer and overwrite the state the target loads.
        if (playerStateSaves.isPending(playerId)) {
            return CompletableFuture.completedFuture(TransferResult.Refused(TransferRefusedReason.ALREADY_TRANSFERRING))
        }
        transferringPlayers.start(playerId)?.let { reason ->
            return CompletableFuture.completedFuture(TransferResult.Refused(reason))
        }
        // After start, so the release puts the player on cooldown: a player walking along the border is checked once per cooldown.
        if (!transfers.isAvailable) {
            transferringPlayers.release(playerId)
            return CompletableFuture.failedFuture(TransferNotSentException(playerId))
        }
        val (state, entities) = try {
            if (!departures.allowDeparture(playerId = playerId, cause = cause)) return cancelled(playerId)
            playerStates.capture(playerId) to transferEntities.detach(playerId)
        } catch (exception: PlayerStateCaptureCancelledException) {
            return cancelled(playerId)
        } catch (exception: RuntimeException) {
            transferringPlayers.release(playerId)
            throw exception
        }
        val pending = try {
            transfers.transfer(
                state = state,
                from = from,
                to = to,
                cause = cause,
                entities = entities,
                targetWorld = targetWorld,
                arrivalAction = arrivalAction,
            )
        } catch (exception: RuntimeException) {
            transferEntities.attach(playerId = playerId, entities = entities)
            transferringPlayers.release(playerId)
            throw exception
        }
        return pending.whenCompleteAsync(
            { result, failure ->
                if (staysInSector(result, failure)) {
                    transferEntities.attach(playerId = playerId, entities = entities)
                    transferringPlayers.release(playerId)
                }
            },
            serverThread,
        )
    }

    private fun cancelled(playerId: UUID): CompletableFuture<TransferResult> {
        transferringPlayers.release(playerId)
        return CompletableFuture.completedFuture(TransferResult.Cancelled(TransferCancelledReason.EVENT_CANCELLED))
    }

    private fun staysInSector(result: TransferResult?, failure: Throwable?): Boolean {
        if (failure == null) return result !is TransferResult.Accepted
        val cause = (failure as? CompletionException)?.cause ?: failure
        return cause is TransferNotSentException
    }
}
