package dev.klosek.sectors.backend.domain.exception

class StateStorageException(cause: Throwable) : RuntimeException("the player state store failed", cause)
