package dev.klosek.sectors.backend.application.players.service

import java.util.UUID
import java.util.concurrent.locks.ReentrantLock

class PlayerLocks(stripes: Int = 64) {
    private val locks = Array(stripes) { ReentrantLock() }

    fun lockFor(playerId: UUID): ReentrantLock = locks[Math.floorMod(playerId.hashCode(), locks.size)]
}
