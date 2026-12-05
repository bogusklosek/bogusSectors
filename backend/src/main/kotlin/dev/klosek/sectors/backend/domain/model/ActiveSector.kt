package dev.klosek.sectors.backend.domain.model

private const val MILLISECONDS_PER_TICK = 50.0

/** [reservedSlots] are players routed here since the last heartbeat, so [stats] does not count them yet. */
data class ActiveSector(
    val descriptor: SectorDescriptor,
    val stats: SectorStats,
    val reservedSlots: Int = 0,
) {
    val expectedPlayers: Int
        get() = stats.onlinePlayers + reservedSlots

    val isFull: Boolean
        get() = expectedPlayers >= descriptor.maxPlayers

    val playerShare: Double
        get() = expectedPlayers.toDouble() / descriptor.maxPlayers

    val tickShare: Double
        get() = stats.mspt / MILLISECONDS_PER_TICK

    /** Bottleneck share of capacity in use: player slots or tick budget. */
    val load: Double
        get() = maxOf(playerShare, tickShare)
}
