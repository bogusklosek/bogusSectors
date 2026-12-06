package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.backend.domain.model.Transfer
import java.time.Duration
import java.util.UUID

/** Thread-safe, with at most one stored transfer per player. */
interface TransferRepository {
    /** Stores [transfer] unless its player already has one; returns false then. */
    fun create(transfer: Transfer): Boolean

    fun findByPlayer(playerId: UUID): Transfer?

    /** Removes [transfer] only while it is still the stored one (data class equality); false when it is gone or replaced. */
    fun remove(transfer: Transfer): Boolean

    /** Removes every transfer expired at [nowNanos]; a transfer stored meanwhile in its place is kept. */
    fun removeExpired(nowNanos: Long, timeout: Duration): Unit
}
