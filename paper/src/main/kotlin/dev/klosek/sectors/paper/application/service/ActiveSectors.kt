package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.paper.domain.repository.SectorDirectoryGateway
import java.util.concurrent.CompletableFuture

/** The active sectors of every world, refreshed from the backend; [world] is the world of this sector. */
class ActiveSectors(
    private val directory: SectorDirectoryGateway,
    private val world: WorldType,
) {
    // Replaced whole from the I/O thread and read on the server thread.
    @Volatile
    private var sectors: List<SectorInfo> = emptyList()

    /** A failed refresh keeps the last known sectors. */
    fun refresh(): CompletableFuture<Void> =
        directory.activeSectors().thenAccept { listed -> sectors = listed }

    fun all(): List<SectorInfo> = sectors

    fun sectorAt(world: WorldType, blockX: Int, blockZ: Int): SectorInfo? =
        sectors.firstOrNull { it.world == world && it.bounds.contains(blockX = blockX, blockZ = blockZ) }

    /** The name of the sector of this sector's world holding the block. */
    fun nameAt(blockX: Int, blockZ: Int): String? = sectorAt(world = world, blockX = blockX, blockZ = blockZ)?.name

    fun hasSectorAt(blockX: Int, blockZ: Int): Boolean = nameAt(blockX = blockX, blockZ = blockZ) != null
}
