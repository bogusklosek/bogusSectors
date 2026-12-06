package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.paper.domain.exception.PlayerNotOnlineException
import java.util.UUID

interface DepartureGateway {

    /**
     * Asks the plugins on this sector whether the player may leave it for [cause]; false keeps them here. Server thread only.
     *
     * @throws PlayerNotOnlineException when the player is not on this server.
     */
    fun allowDeparture(playerId: UUID, cause: TransferCause): Boolean
}
