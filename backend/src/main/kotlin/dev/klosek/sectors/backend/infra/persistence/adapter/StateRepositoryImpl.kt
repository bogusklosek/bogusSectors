package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.backend.infra.persistence.mapper.toDocument
import dev.klosek.sectors.backend.infra.persistence.mapper.toPlayerState
import dev.klosek.sectors.backend.infra.persistence.repository.StateMongoRepository
import dev.klosek.sectors.common.sector.PlayerState
import java.util.UUID

class StateRepositoryImpl(private val mongo: StateMongoRepository) : StateRepository {
    override fun findById(playerId: UUID): PlayerState? =
        mongo.findById(playerId).map { document -> document.toPlayerState() }.orElse(null)

    override fun save(state: PlayerState) {
        mongo.save(state.toDocument())
    }
}
