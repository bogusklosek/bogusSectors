package dev.klosek.sectors.paper.domain.exception

import java.util.UUID

sealed class PlayerStateException(
    val playerId: UUID,
    message: String,
) : RuntimeException(message)

class PlayerNotOnlineException(playerId: UUID) :
    PlayerStateException(playerId, "Player $playerId is not online")

class PlayerStateCaptureCancelledException(playerId: UUID) :
    PlayerStateException(playerId, "Capturing the state of player $playerId was cancelled by an event listener")
