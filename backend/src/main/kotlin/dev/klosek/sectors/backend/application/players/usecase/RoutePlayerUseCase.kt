package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.backend.domain.repository.TransferRepository
import dev.klosek.sectors.backend.domain.service.SpawnSectorSelector
import dev.klosek.sectors.common.sector.SectorType
import java.time.Duration
import java.util.UUID

class RoutePlayerUseCase(
    private val sectors: SectorRepository,
    private val states: StateRepository,
    private val transfers: TransferRepository,
    private val spawnSelector: SpawnSectorSelector,
    private val transferTimeout: Duration,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    /** The sector the player joins first; null when no sector can take them. */
    operator fun invoke(playerId: UUID): SectorId? {
        val pending = transfers.findByPlayer(playerId)?.takeUnless { it.refused || it.isExpiredAt(nowNanos = nanoTime(), timeout = transferTimeout) }
        // A player who disconnected mid-transfer finishes it, because only the target's join is accepted until it expires.
        if (pending != null && sectors.findById(pending.target)?.toActiveSector() != null) return pending.target
        val owner = states.findById(playerId)?.let { sectors.findById(SectorId(it.lastSector)) }
        if (owner != null && owner.descriptor.type == SectorType.WORLD && owner.toActiveSector() != null) return owner.descriptor.id
        return spawnSelector.reserveSlot()?.descriptor?.id
    }
}
