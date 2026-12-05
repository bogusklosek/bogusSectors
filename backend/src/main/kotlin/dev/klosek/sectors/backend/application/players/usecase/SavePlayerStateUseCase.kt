package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.application.players.service.PlayerLocks
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.common.sector.PlayerState
import kotlin.concurrent.withLock

class SavePlayerStateUseCase(
    private val sectors: SectorRepository,
    private val states: StateRepository,
    private val locks: PlayerLocks,
) {
    operator fun invoke(gateway: ClientGateway, state: PlayerState): Boolean {
        val sender = sectors.findByGateway(gateway)?.descriptor?.id ?: return false
        return locks.lockFor(state.uuid).withLock {
            val stored = states.findById(state.uuid)
            if (stored != null && stored.lastSector != sender.value) return@withLock false
            states.save(state.copy(lastSector = sender.value))
            true
        }
    }
}
