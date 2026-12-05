package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.paper.domain.exception.PlayerNotOnlineException
import dev.klosek.sectors.paper.domain.exception.PlayerStateCaptureCancelledException
import java.util.UUID

interface PlayerStateGateway {

    /**
     * @throws PlayerNotOnlineException when the player is not online.
     * @throws PlayerStateCaptureCancelledException when an event listener cancels the capture.
     */
    fun capture(playerId: UUID): PlayerState

    /**
     * Applies [state] to the player it belongs to. Does nothing when an event listener cancels it.
     *
     * @throws PlayerNotOnlineException when the player is not online.
     */
    fun apply(state: PlayerState)
}
