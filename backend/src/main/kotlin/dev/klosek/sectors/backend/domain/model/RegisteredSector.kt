package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import java.time.Duration

/**
 * [stats] is null while the sector is inactive: before its first heartbeat and after an eviction.
 * [reservedSlots] counts players routed here since the last heartbeat.
 */
data class RegisteredSector(
    val descriptor: SectorDescriptor,
    val gateway: ClientGateway,
    val stats: SectorStats? = null,
    val lastHeartbeatNanos: Long = 0L,
    val reservedSlots: Int = 0,
) {
    // shortcut: players still connecting when the heartbeat is sent drop out of the count; track arrivals per player if bursts still overfill.
    fun heartbeat(stats: SectorStats, nowNanos: Long): RegisteredSector =
        copy(stats = stats, lastHeartbeatNanos = nowNanos, reservedSlots = 0)

    fun reserveSlot(): RegisteredSector = copy(reservedSlots = reservedSlots + 1)

    fun isStaleAt(nowNanos: Long, timeout: Duration): Boolean =
        stats != null && nowNanos - lastHeartbeatNanos > timeout.toNanos()

    fun deactivate(): RegisteredSector = copy(stats = null)

    fun toActiveSector(): ActiveSector? =
        stats?.let { ActiveSector(descriptor = descriptor, stats = it, reservedSlots = reservedSlots) }
}
