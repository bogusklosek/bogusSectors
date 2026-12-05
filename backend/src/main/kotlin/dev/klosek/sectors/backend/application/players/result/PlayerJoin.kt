package dev.klosek.sectors.backend.application.players.result

import dev.klosek.sectors.backend.domain.model.Transfer
import dev.klosek.sectors.common.sector.PlayerState
import java.time.Duration

sealed interface PlayerJoin {
    /** [state] is null for a new player. [transfer] is the transfer to this sector the join completes, if any. */
    data class Accepted(val state: PlayerState?, val transfer: Transfer?, val transferCooldown: Duration) : PlayerJoin

    /** The player is transferring to another sector. */
    data object Refused : PlayerJoin
}
