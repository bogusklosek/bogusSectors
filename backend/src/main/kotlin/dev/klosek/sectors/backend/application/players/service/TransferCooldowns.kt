package dev.klosek.sectors.backend.application.players.service

import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** How long each player must wait after a finished transfer before the next one. Thread-safe. */
class TransferCooldowns(
    cooldown: Duration,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    private val cooldownNanos = cooldown.toNanos()
    private val endNanos = ConcurrentHashMap<UUID, Long>()
    private val nextSweepNanos = AtomicLong(nanoTime() + cooldownNanos)

    fun start(playerId: UUID): Unit {
        val now = nanoTime()
        endNanos[playerId] = now + cooldownNanos
        sweepExpired(now)
    }

    /** Zero once the cooldown is over. */
    fun remaining(playerId: UUID): Duration {
        val end = endNanos[playerId] ?: return Duration.ZERO
        val left = end - nanoTime()
        if (left > 0) return Duration.ofNanos(left)
        endNanos.remove(playerId, end)
        return Duration.ZERO
    }

    internal fun trackedPlayers(): Int = endNanos.size

    // One sweep per cooldown at most, so the map holds only the last two cooldowns' transfers and no transfer pays for a full scan.
    private fun sweepExpired(now: Long): Unit {
        val due = nextSweepNanos.get()
        if (now - due < 0 || !nextSweepNanos.compareAndSet(due, now + cooldownNanos)) return
        // removeIf on the values view removes an entry only if it still holds the tested value, so a cooldown restarted meanwhile stays.
        endNanos.values.removeIf { end -> end - now <= 0 }
    }
}
