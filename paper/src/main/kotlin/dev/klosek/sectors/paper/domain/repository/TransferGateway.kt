package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import java.util.concurrent.CompletableFuture

interface TransferGateway {

    /** False while the backend cannot be reached, so a transfer would fail before it is sent. */
    val isAvailable: Boolean

    /**
     * Asks the backend to move the owner of [state] from [from] toward [to]; [state] becomes the player's state on the target
     * and [entities] are spawned there with them. [cause] tells the backend how to find the target sector, and a respawn
     * skips the transfer cooldown. [targetWorld] is the world of [to] for [TransferCause.PLUGIN], and the target runs
     * [arrivalAction] once the player joined it.
     *
     * Fails with [TransferNotSentException] when the request never left this server. Any other failure leaves the outcome
     * unknown: the backend may still move the player.
     */
    fun transfer(
        state: PlayerState,
        from: SectorLocation,
        to: SectorLocation,
        cause: TransferCause,
        entities: TransferEntities,
        targetWorld: WorldType?,
        arrivalAction: ArrivalAction?,
    ): CompletableFuture<TransferResult>
}
