package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.backend.domain.model.Transfer
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class FakeTransferRepository : TransferRepository {
    private val transfers = ConcurrentHashMap<UUID, Transfer>()

    override fun create(transfer: Transfer): Boolean = transfers.putIfAbsent(transfer.playerId, transfer) == null

    override fun findByPlayer(playerId: UUID): Transfer? = transfers[playerId]

    override fun remove(transfer: Transfer): Boolean = transfers.remove(transfer.playerId, transfer)

    override fun removeExpired(nowNanos: Long, timeout: Duration): Unit {
        transfers.values.removeIf { it.isExpiredAt(nowNanos = nowNanos, timeout = timeout) }
    }
}
