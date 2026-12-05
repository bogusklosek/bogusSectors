package dev.klosek.sectors.paper.domain.exception

import java.util.UUID

class PlayerStateTooLargeException(playerId: UUID, cause: Throwable) :
    RuntimeException("The state of player $playerId does not fit in one packet to the backend", cause)
