package dev.klosek.sectors.paper.domain.exception

import java.util.UUID

sealed class PlayerStateException(
    val playerId: UUID,
    message: String,
) : RuntimeException(message)

class PlayerNotOnlineException(playerId: UUID) :
    PlayerStateException(playerId, "Player $playerId is not online")
