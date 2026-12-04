package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository

class RecordSectorHeartbeatUseCase(
    private val sectors: SectorRepository,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    operator fun invoke(gateway: ClientGateway, stats: SectorStats): Boolean {
        while (true) {
            val current = sectors.findByGateway(gateway) ?: return false
            // Retry: an eviction or another heartbeat may have replaced the entry in between.
            val updated = current.heartbeat(stats = stats, nowNanos = nanoTime())
            if (sectors.replace(expected = current, updated = updated)) return true
        }
    }
}
