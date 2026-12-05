package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.paper.domain.repository.SectorDirectoryGateway
import java.util.concurrent.CompletableFuture

/** The active sectors of this sector's world, refreshed from the backend, for finding the sector beyond a border. */
class NeighborSectors(
    private val directory: SectorDirectoryGateway,
    private val world: WorldType,
) {
    // Replaced whole from the I/O thread and read on the server thread.
    @Volatile
    private var sectors: List<SectorInfo> = emptyList()

    /** A failed refresh keeps the last known sectors. */
    fun refresh(): CompletableFuture<Void> =
        directory.activeSectors().thenAccept { listed -> sectors = listed.filter { it.world == world } }

    fun nameAt(blockX: Int, blockZ: Int): String? =
        sectors.firstOrNull { blockX in it.bounds.minX..it.bounds.maxX && blockZ in it.bounds.minZ..it.bounds.maxZ }?.name

    fun hasSectorAt(blockX: Int, blockZ: Int): Boolean = nameAt(blockX = blockX, blockZ = blockZ) != null
}
