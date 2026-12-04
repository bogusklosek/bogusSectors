package dev.klosek.sectors.backend.domain.model

data class ActiveSector(val descriptor: SectorDescriptor, val stats: SectorStats) {
    val isFull: Boolean
        get() = stats.onlinePlayers >= descriptor.maxPlayers
}
