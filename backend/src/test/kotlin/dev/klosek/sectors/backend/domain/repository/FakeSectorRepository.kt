package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorId

internal class FakeSectorRepository(
    private val onSave: (RegisteredSector) -> Unit = {},
) : SectorRepository {
    private val sectors = mutableListOf<RegisteredSector>()

    override fun save(sector: RegisteredSector): RegisteredSector? {
        sectors.removeAll { stored -> stored.gateway == sector.gateway }
        val displaced = sectors.firstOrNull { stored -> stored.descriptor.id == sector.descriptor.id }
        sectors.removeAll { stored -> stored.descriptor.id == sector.descriptor.id }
        sectors += sector
        onSave(sector)
        return displaced
    }

    override fun findByGateway(gateway: ClientGateway): RegisteredSector? =
        sectors.firstOrNull { stored -> stored.gateway == gateway }

    override fun findById(id: SectorId): RegisteredSector? =
        sectors.firstOrNull { stored -> stored.descriptor.id == id }

    override fun replace(expected: RegisteredSector, updated: RegisteredSector): Boolean {
        val index = sectors.indexOfFirst { stored -> stored.descriptor.id == expected.descriptor.id }
        if (index < 0 || sectors[index] !== expected) return false
        sectors[index] = updated
        return true
    }

    override fun remove(gateway: ClientGateway): Boolean =
        sectors.removeAll { stored -> stored.gateway == gateway }

    override fun findAll(): List<RegisteredSector> = sectors.toList()
}
