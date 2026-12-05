package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.model.Transfer
import dev.klosek.sectors.backend.domain.repository.TransferRepository
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TransferRepositoryImpl : TransferRepository {
    private val transfersByPlayer = ConcurrentHashMap<UUID, Transfer>()

    override fun create(transfer: Transfer): Boolean = transfersByPlayer.putIfAbsent(transfer.playerId, transfer) == null

    override fun findByPlayer(playerId: UUID): Transfer? = transfersByPlayer[playerId]

    override fun remove(transfer: Transfer): Boolean = transfersByPlayer.remove(transfer.playerId, transfer)
}
