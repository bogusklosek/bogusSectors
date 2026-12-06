package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.paper.domain.exception.PlayerNotOnlineException
import java.util.UUID

interface PlayerStateGateway {

    /**
     * @throws PlayerNotOnlineException when the player is not online.
     */
    fun capture(playerId: UUID): PlayerState

    /**
     * Applies [state] to the player it belongs to.
     *
     * @throws PlayerNotOnlineException when the player is not online.
     */
    fun apply(state: PlayerState)
}
