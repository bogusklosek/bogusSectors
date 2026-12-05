package dev.klosek.sectors.backend.domain.service

import dev.klosek.sectors.backend.domain.model.ActiveSector
import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.sector.SectorType

// On equal bottlenecks the sum decides by the other resource, so idle spawns whose mspt outweighs their players still alternate.
private val LEAST_LOADED: Comparator<ActiveSector> =
    compareBy<ActiveSector> { it.load }.thenBy { it.playerShare + it.tickShare }

class SpawnSectorSelector(private val sectors: SectorRepository) {
    /** Picks the least loaded open spawn and reserves a slot there, so the next pick before its heartbeat counts this player. */
    fun reserveSlot(): ActiveSector? {
        while (true) {
            val chosen = leastLoaded() ?: return null
            // Retry: a heartbeat, an eviction or another join may have replaced the entry since the read.
            if (sectors.replace(expected = chosen, updated = chosen.reserveSlot())) return chosen.toActiveSector()
        }
    }

    /** The least loaded open spawn, without reserving a slot there. */
    fun leastLoaded(): RegisteredSector? =
        sectors.findAll()
            .filter { sector -> sector.descriptor.type == SectorType.SPAWN }
            .mapNotNull { sector -> sector.toActiveSector()?.let { active -> sector to active } }
            .filterNot { (_, active) -> active.isFull }
            .minWithOrNull(compareBy(LEAST_LOADED) { (_, active) -> active })
            ?.first
}
