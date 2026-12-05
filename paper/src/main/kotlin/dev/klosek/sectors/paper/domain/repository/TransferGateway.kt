package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.sector.PlayerState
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
     * and [entities] are spawned there with them. [respawn] marks a dead player sent to their respawn point, which the backend
     * moves even during the transfer cooldown.
     *
     * Fails with [TransferNotSentException] when the request never left this server. Any other failure leaves the outcome
     * unknown: the backend may still move the player.
     */
    fun transfer(
        state: PlayerState,
        from: SectorLocation,
        to: SectorLocation,
        respawn: Boolean,
        entities: TransferEntities,
    ): CompletableFuture<TransferResult>
}
