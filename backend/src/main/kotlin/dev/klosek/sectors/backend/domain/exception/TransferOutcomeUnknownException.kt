package dev.klosek.sectors.backend.domain.exception

import java.util.UUID

class TransferOutcomeUnknownException(playerId: UUID, cause: Throwable) :
    RuntimeException("the proxy did not confirm moving player $playerId and may still move them", cause)
