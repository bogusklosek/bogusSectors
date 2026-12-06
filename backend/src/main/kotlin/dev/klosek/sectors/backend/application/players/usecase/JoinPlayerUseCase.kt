package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.application.players.result.PlayerJoin
import dev.klosek.sectors.backend.application.players.service.PlayerLocks
import dev.klosek.sectors.backend.application.players.service.TransferCooldowns
import dev.klosek.sectors.backend.domain.exception.SectorNotRegisteredException
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.backend.domain.repository.TransferRepository
import dev.klosek.sectors.common.sector.PlayerState
import java.time.Duration
import java.util.UUID
import kotlin.concurrent.withLock

class JoinPlayerUseCase(
    private val sectors: SectorRepository,
    private val states: StateRepository,
    private val transfers: TransferRepository,
    private val locks: PlayerLocks,
    private val cooldowns: TransferCooldowns,
    private val transferTimeout: Duration,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    operator fun invoke(gateway: ClientGateway, playerId: UUID): PlayerJoin {
        val joined = sectors.findByGateway(gateway)?.descriptor?.id ?: throw SectorNotRegisteredException()
        return locks.lockFor(playerId).withLock {
            val transfer = transfers.findByPlayer(playerId)
            val pending = transfer?.takeUnless { it.isExpiredAt(nowNanos = nanoTime(), timeout = transferTimeout) }
            val blocked = when {
                pending == null -> false
                pending.refused -> pending.target == joined
                else -> pending.target != joined
            }
            if (blocked) return@withLock PlayerJoin.Refused
            transfer?.let { transfers.remove(it) }
            // A refused transfer only keeps the player off its target, so any other sector takes them as a plain join.
            val completed = pending?.takeUnless { it.refused }
            if (completed != null) cooldowns.start(playerId)
            PlayerJoin.Accepted(
                state = claim(states.findById(playerId), joined),
                transfer = completed,
                transferCooldown = cooldowns.remaining(playerId),
            )
        }
    }

    private fun claim(stored: PlayerState?, joined: SectorId): PlayerState? =
        if (stored == null || stored.lastSector == joined.value) {
            stored
        } else {
            stored.copy(lastSector = joined.value).also { states.save(it) }
        }
}
