package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.backend.domain.exception.StateStorageException
import dev.klosek.sectors.common.sector.PlayerState
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class FakeStateRepository : StateRepository {
    private val states = ConcurrentHashMap<UUID, PlayerState>()
    var failure: StateStorageException? = null

    override fun findById(playerId: UUID): PlayerState? {
        failure?.let { throw it }
        return states[playerId]
    }

    override fun save(state: PlayerState) {
        failure?.let { throw it }
        states[state.uuid] = state
    }
}
