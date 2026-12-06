package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.application.players.service.PlayerLocks
import dev.klosek.sectors.backend.application.players.service.TransferCooldowns
import dev.klosek.sectors.backend.domain.exception.StateStorageException
import dev.klosek.sectors.backend.domain.exception.TransferOutcomeUnknownException
import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.Transfer
import dev.klosek.sectors.backend.domain.model.TransferDestination
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.ProxyRepository
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.backend.domain.repository.TransferRepository
import dev.klosek.sectors.backend.domain.service.PortalDestinationResolver
import dev.klosek.sectors.backend.domain.service.TransferDestinationResolver
import dev.klosek.sectors.common.connection.ConnectionClosedException
import dev.klosek.sectors.common.connection.RequestTimeoutException
import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.ProxyMovePlayerRequest
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor
import kotlin.concurrent.withLock
import org.slf4j.LoggerFactory

class TransferPlayerUseCase(
    private val sectors: SectorRepository,
    private val destinations: TransferDestinationResolver,
    private val portals: PortalDestinationResolver,
    private val states: StateRepository,
    private val transfers: TransferRepository,
    private val proxies: ProxyRepository,
    private val locks: PlayerLocks,
    private val cooldowns: TransferCooldowns,
    private val transferTimeout: Duration,
    private val executor: Executor,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    private val log = LoggerFactory.getLogger(TransferPlayerUseCase::class.java)

    operator fun invoke(
        gateway: ClientGateway,
        playerId: UUID,
        fromLocation: SectorLocation,
        toLocation: SectorLocation,
        state: PlayerState,
        cause: TransferCause,
        entities: TransferEntities,
        targetWorld: WorldType? = null,
        arrivalAction: ArrivalAction? = null,
    ): CompletableFuture<TransferResult> {
        require(state.uuid == playerId) { "state belongs to ${state.uuid}, not to $playerId" }
        val source = sectors.findByGateway(gateway)?.descriptor ?: return refused(TransferRefusedReason.PLAYER_NOT_FOUND)
        // A respawn transfer carries a dead player to their bed, which the cooldown must not keep from them.
        if (cause != TransferCause.RESPAWN && !cooldowns.remaining(playerId).isZero) return refused(TransferRefusedReason.TRANSFER_COOLDOWN)
        val destination = destinationFor(source = source, from = fromLocation, to = toLocation, state = state, cause = cause, targetWorld = targetWorld)
            ?: return refused(TransferRefusedReason.UNKNOWN_SECTOR)
        if (destination.sector.descriptor.id == source.id) return refused(TransferRefusedReason.ALREADY_IN_SECTOR)
        val target = destination.sector.descriptor.id
        val proxy = proxies.find()?.takeIf { it.isOpen } ?: return refused(TransferRefusedReason.PROXY_OFFLINE)
        reserveSlot(target)?.let { return refused(it) }
        val transfer = try {
            locks.lockFor(playerId).withLock {
                val stored = states.findById(playerId)
                if (stored != null && stored.lastSector != source.id.value) return refused(TransferRefusedReason.PLAYER_NOT_FOUND)
                val pending = transfers.findByPlayer(playerId)
                if (pending != null) {
                    if (!pending.refused && !pending.isExpiredAt(nowNanos = nanoTime(), timeout = transferTimeout)) {
                        return refused(TransferRefusedReason.ALREADY_TRANSFERRING)
                    }
                    transfers.remove(pending)
                }
                states.save(state.copy(lastSector = source.id.value))
                val reserved = Transfer(
                    playerId = playerId,
                    source = source.id,
                    target = target,
                    targetLocation = destination.location,
                    createdAtNanos = nanoTime(),
                    cause = cause,
                    entities = entities,
                    arrivalAction = arrivalAction,
                )
                check(transfers.create(reserved)) { "player $playerId still has a transfer under its lock" }
                reserved
            }
        } catch (failure: StateStorageException) {
            log.warn("transfer of {} refused, the player store failed", playerId, failure)
            return refused(TransferRefusedReason.STORAGE_UNAVAILABLE)
        }
        // handleAsync: settleRefusal blocks on MongoDB, and the proxy answer completes on the Netty I/O thread.
        return proxy.request(ProxyMovePlayerRequest(uuid = playerId, sector = target.value)).handleAsync({ response, failure ->
            val cause = failure?.let { (it as? CompletionException)?.cause ?: it }
            // The proxy may still move the player, so the transfer stays and lets the target take them until it expires.
            if (cause is RequestTimeoutException || cause is ConnectionClosedException) {
                throw TransferOutcomeUnknownException(playerId = playerId, cause = cause)
            }
            val refusal = if (cause != null) TransferRefusedReason.PROXY_OFFLINE else response.refusedReason
            if (refusal == null) {
                TransferResult.Accepted
            } else {
                settleRefusal(transfer, refusal)
                TransferResult.Refused(refusal)
            }
        }, executor)
    }

    private fun settleRefusal(transfer: Transfer, refusal: TransferRefusedReason) {
        locks.lockFor(transfer.playerId).withLock {
            if (transfers.remove(transfer)) {
                if (refusal != TransferRefusedReason.ALREADY_IN_SECTOR) {
                    check(transfers.create(transfer.copy(refused = true))) { "player ${transfer.playerId} still has a transfer under its lock" }
                }
                return
            }
            // The target's login may have claimed the player already, so the proxy's refusal hands them back.
            if (refusal == TransferRefusedReason.ALREADY_IN_SECTOR || transfers.findByPlayer(transfer.playerId) != null) return
            val stored = states.findById(transfer.playerId) ?: return
            if (stored.lastSector == transfer.target.value) states.save(stored.copy(lastSector = transfer.source.value))
        }
    }

    private fun destinationFor(
        source: SectorDescriptor,
        from: SectorLocation,
        to: SectorLocation,
        state: PlayerState,
        cause: TransferCause,
        targetWorld: WorldType?,
    ): TransferDestination? =
        when (cause) {
            TransferCause.MOVE -> destinations.resolve(source = source, from = from, to = to)
            TransferCause.NETHER_PORTAL -> portals.netherPortal(source = source, from = from)
            TransferCause.END_PORTAL -> portals.endPortal(source = source, respawnPoint = state.respawnPoint)
            TransferCause.END_GATEWAY -> portals.endGateway(source = source, exit = to)
            TransferCause.RESPAWN -> portals.respawn(source = source, respawnPoint = state.respawnPoint)
            TransferCause.PLUGIN -> targetWorld?.let { portals.pointIn(world = it, location = to) }
        }

    // A refusal after this point leaves the slot reserved until the next heartbeat resets reservedSlots, about a second.
    private fun reserveSlot(target: SectorId): TransferRefusedReason? {
        while (true) {
            val current = sectors.findById(target) ?: return TransferRefusedReason.SECTOR_OFFLINE
            val active = current.toActiveSector() ?: return TransferRefusedReason.SECTOR_OFFLINE
            if (active.isFull) return TransferRefusedReason.FULL
            // Retry: a heartbeat or another reservation may have replaced the entry since the read.
            if (sectors.replace(expected = current, updated = current.reserveSlot())) return null
        }
    }

    private fun refused(reason: TransferRefusedReason): CompletableFuture<TransferResult> =
        CompletableFuture.completedFuture(TransferResult.Refused(reason))
}
