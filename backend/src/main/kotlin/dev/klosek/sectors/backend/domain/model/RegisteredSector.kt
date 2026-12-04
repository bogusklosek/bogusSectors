package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import java.time.Duration

/** [stats] is null while the sector is inactive: before its first heartbeat and after an eviction. */
data class RegisteredSector(
    val descriptor: SectorDescriptor,
    val gateway: ClientGateway,
    val stats: SectorStats? = null,
    val lastHeartbeatNanos: Long = 0L,
) {
    fun heartbeat(stats: SectorStats, nowNanos: Long): RegisteredSector =
        copy(stats = stats, lastHeartbeatNanos = nowNanos)

    fun isStaleAt(nowNanos: Long, timeout: Duration): Boolean =
        stats != null && nowNanos - lastHeartbeatNanos > timeout.toNanos()

    fun deactivate(): RegisteredSector = copy(stats = null)

    fun toActiveSector(): ActiveSector? = stats?.let { ActiveSector(descriptor = descriptor, stats = it) }
}
