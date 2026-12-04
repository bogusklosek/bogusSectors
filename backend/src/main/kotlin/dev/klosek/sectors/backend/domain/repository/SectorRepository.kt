package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorId

interface SectorRepository {
    /**
     * Stores [sector] under its id. A gateway holds at most one sector, so its earlier entry (any id) is dropped.
     * Returns the sector it displaced only when that sector belonged to ANOTHER gateway, else null.
     */
    fun save(sector: RegisteredSector): RegisteredSector?

    fun findByGateway(gateway: ClientGateway): RegisteredSector?

    fun findById(id: SectorId): RegisteredSector?

    /** Stores [updated] only if [expected] is still the stored instance (identity, ===). [updated] keeps the id and gateway. */
    fun replace(expected: RegisteredSector, updated: RegisteredSector): Boolean

    /** Removes the sector held by [gateway]; false when it holds none (e.g. it was replaced). */
    fun remove(gateway: ClientGateway): Boolean

    /** A consistent copy of all sectors. */
    fun findAll(): List<RegisteredSector>
}
