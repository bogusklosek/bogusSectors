package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.SectorRepository

class SectorRepositoryImpl : SectorRepository {
    private val lock = Any()
    private val sectorsById = HashMap<SectorId, RegisteredSector>()
    private val idsByGateway = HashMap<ClientGateway, SectorId>()

    override fun save(sector: RegisteredSector): RegisteredSector? =
        synchronized(lock) {
            val id = sector.descriptor.id
            idsByGateway.remove(sector.gateway)?.let { earlierId -> sectorsById.remove(earlierId) }
            val displaced = sectorsById.put(id, sector)
            displaced?.let { previous -> idsByGateway.remove(previous.gateway) }
            idsByGateway[sector.gateway] = id
            displaced
        }

    override fun findByGateway(gateway: ClientGateway): RegisteredSector? =
        synchronized(lock) {
            idsByGateway[gateway]?.let { id -> sectorsById[id] }
        }

    override fun findById(id: SectorId): RegisteredSector? =
        synchronized(lock) { sectorsById[id] }

    override fun replace(expected: RegisteredSector, updated: RegisteredSector): Boolean {
        require(updated.descriptor.id == expected.descriptor.id && updated.gateway === expected.gateway) {
            "replace must keep the id and the gateway of the expected sector"
        }
        return synchronized(lock) {
            val id = expected.descriptor.id
            if (sectorsById[id] !== expected) return@synchronized false
            sectorsById[id] = updated
            true
        }
    }

    override fun remove(gateway: ClientGateway): Boolean =
        synchronized(lock) {
            val id = idsByGateway.remove(gateway) ?: return@synchronized false
            sectorsById.remove(id)
            true
        }

    override fun findAll(): List<RegisteredSector> =
        synchronized(lock) { sectorsById.values.toList() }
}
