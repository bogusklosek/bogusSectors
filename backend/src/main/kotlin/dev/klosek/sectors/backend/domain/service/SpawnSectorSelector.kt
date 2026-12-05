package dev.klosek.sectors.backend.domain.service

import dev.klosek.sectors.backend.domain.model.ActiveSector
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.sector.SectorType

// On equal bottlenecks the sum decides by the other resource, so idle spawns whose mspt outweighs their players still alternate.
private val LEAST_LOADED: Comparator<ActiveSector> =
    compareBy<ActiveSector> { it.load }.thenBy { it.playerShare + it.tickShare }

class SpawnSectorSelector(private val sectors: SectorRepository) {
    /** Picks the least loaded open spawn and reserves a slot there, so the next pick before its heartbeat counts this player. */
    fun reserveSlot(): ActiveSector? {
        while (true) {
            val spawns = sectors.findAll().filter { sector -> sector.descriptor.type == SectorType.SPAWN }
            val best = spawns
                .mapNotNull { sector -> sector.toActiveSector() }
                .filterNot { active -> active.isFull }
                .minWithOrNull(LEAST_LOADED)
                ?: return null
            val chosen = spawns.first { sector -> sector.descriptor.id == best.descriptor.id }
            // Retry: a heartbeat, an eviction or another join may have replaced the entry since the read.
            if (sectors.replace(expected = chosen, updated = chosen.reserveSlot())) return best
        }
    }
}
