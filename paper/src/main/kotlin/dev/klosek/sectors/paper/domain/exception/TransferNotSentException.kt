package dev.klosek.sectors.paper.domain.exception

import java.util.UUID

class TransferNotSentException(playerId: UUID, cause: Throwable? = null) :
    RuntimeException("The transfer request of player $playerId never reached the backend", cause)
