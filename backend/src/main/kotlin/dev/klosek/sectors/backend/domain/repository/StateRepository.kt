package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.common.sector.PlayerState
import java.util.UUID

/** Blocking: call it only from a worker thread, never from the Netty I/O thread. */
interface StateRepository {
    fun findById(playerId: UUID): PlayerState?

    fun save(state: PlayerState)
}
