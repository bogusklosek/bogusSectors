package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.common.sector.PlayerState
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class FakeStateRepository : StateRepository {
    private val states = ConcurrentHashMap<UUID, PlayerState>()

    override fun findById(playerId: UUID): PlayerState? = states[playerId]

    override fun save(state: PlayerState) {
        states[state.uuid] = state
    }
}
