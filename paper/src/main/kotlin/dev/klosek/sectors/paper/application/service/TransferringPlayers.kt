package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.transfer.TransferRefusedReason
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

/** Players whose state was captured for a transfer and must not change until they leave. Server thread only. */
class TransferringPlayers(
    cooldown: Duration = 2.seconds,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    private val cooldownNanos = cooldown.inWholeNanoseconds
    private val transferring = HashSet<UUID>()
    private val cooldownEnds = HashMap<UUID, Long>()
    private val transferCooldownEnds = HashMap<UUID, Long>()

    fun isTransferring(playerId: UUID): Boolean = playerId in transferring

    /** Null when the transfer may start, and the player then counts as transferring until [release] or [forget]. */
    fun start(playerId: UUID): TransferRefusedReason? {
        if (playerId in transferring) return TransferRefusedReason.ALREADY_TRANSFERRING
        val cooldownEnd = cooldownEnds[playerId]
        if (cooldownEnd != null && nanoTime() - cooldownEnd < 0) return TransferRefusedReason.TRANSFER_COOLDOWN
        transferring.add(playerId)
        return null
    }

    /** Ends a transfer that did not move the player; the next one may start after the cooldown. */
    fun release(playerId: UUID): Unit {
        if (transferring.remove(playerId)) cooldownEnds[playerId] = nanoTime() + cooldownNanos
    }

    /** Starts the backend's transfer cooldown the player joined with; the border pushes them back until it ends. */
    fun startTransferCooldown(playerId: UUID, duration: Duration): Unit {
        if (duration.isPositive()) transferCooldownEnds[playerId] = nanoTime() + duration.inWholeNanoseconds
    }

    fun transferCooldownLeft(playerId: UUID): Duration {
        val end = transferCooldownEnds[playerId] ?: return Duration.ZERO
        val left = end - nanoTime()
        if (left > 0) return left.nanoseconds
        transferCooldownEnds.remove(playerId)
        return Duration.ZERO
    }

    /** Drops everything about a player who left; true when they left mid-transfer. */
    fun forget(playerId: UUID): Boolean {
        cooldownEnds.remove(playerId)
        transferCooldownEnds.remove(playerId)
        return transferring.remove(playerId)
    }
}
