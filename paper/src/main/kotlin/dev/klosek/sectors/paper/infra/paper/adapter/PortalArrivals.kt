package dev.klosek.sectors.paper.infra.paper.adapter

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.paper.domain.model.MainIslandGateway
import org.bukkit.Axis
import org.bukkit.Chunk
import org.bukkit.ChunkSnapshot
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.EndGateway
import org.bukkit.block.data.Orientable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

// shortcut: vanilla searches 128 blocks in the overworld and 16 in the nether; widen it when players miss portals they built.
private const val PORTAL_SEARCH_RADIUS = 16
// Vanilla never builds a nether portal below y 70.
private const val PORTAL_MIN_Y = 70
private const val END_PLATFORM_RADIUS = 2
// Outer End islands start about 1000 blocks out, so a gateway arrival nearer the centre is on the main island.
private const val MAIN_ISLAND_RADIUS = 200.0

/**
 * Readies the place a player who came through a portal lands on, as a single vanilla server would: the nether portal, the End
 * platform or the gateway home. Blocks until the server thread has done the work, so call it off that thread.
 */
class PortalArrivals(
    private val world: World,
    private val worldType: WorldType,
    private val bounds: SectorBounds,
    borderTriggerDistance: Double,
    private val serverThread: Executor,
) {
    // Keeps a found or built portal out of the trigger zone, so arriving there does not start another transfer.
    private val margin = ceil(borderTriggerDistance).toInt() + 2

    /** Where a player who arrived by [arrival] lands instead of [target]. */
    fun prepare(arrival: TransferCause, target: SectorLocation): SectorLocation =
        when {
            arrival == TransferCause.NETHER_PORTAL -> netherPortalArrival(target)
            arrival == TransferCause.END_PORTAL && worldType == WorldType.THE_END ->
                inLoadedChunks(target = target, radius = END_PLATFORM_RADIUS) { buildEndPlatform(target) }
            arrival == TransferCause.END_GATEWAY && hypot(x = target.x, y = target.z) > MAIN_ISLAND_RADIUS ->
                inLoadedChunks(target = target, radius = 0) { buildGatewayHome(target) }
            else -> target
        }

    private fun netherPortalArrival(target: SectorLocation): SectorLocation {
        val snapshots = inLoadedChunks(target = target, radius = PORTAL_SEARCH_RADIUS) { chunks ->
            chunks.map { it.getChunkSnapshot(false, false, false) }
        }
        val portal = nearestPortal(snapshots = snapshots, target = target)
            ?: return inLoadedChunks(target = target, radius = PORTAL_SEARCH_RADIUS) { buildNetherPortal(target) }
        return target.copy(x = portal.x + 0.5, y = portal.y, z = portal.z + 0.5)
    }

    // Reads snapshots, so the search runs off the server thread.
    private fun nearestPortal(snapshots: List<ChunkSnapshot>, target: SectorLocation): Location? {
        val centerX = floor(target.x).toInt()
        val centerZ = floor(target.z).toInt()
        val snapshotsByChunk = snapshots.associateBy { it.x to it.z }
        val portalBottoms = sequence {
            for (x in centerX - PORTAL_SEARCH_RADIUS..centerX + PORTAL_SEARCH_RADIUS) {
                for (z in centerZ - PORTAL_SEARCH_RADIUS..centerZ + PORTAL_SEARCH_RADIUS) {
                    if (!isAwayFromBorders(blockX = x, blockZ = z)) continue
                    val snapshot = snapshotsByChunk[(x shr 4) to (z shr 4)] ?: continue
                    for (y in world.minHeight until world.maxHeight) {
                        if (!snapshot.isPortal(x = x, y = y, z = z)) continue
                        if (y > world.minHeight && snapshot.isPortal(x = x, y = y - 1, z = z)) continue
                        yield(Location(world, x.toDouble(), y.toDouble(), z.toDouble()))
                    }
                }
            }
        }
        val center = Location(world, target.x, target.y, target.z)
        return portalBottoms.minByOrNull { it.distanceSquared(center) }
    }

    // Like vanilla when no portal is near: a 2×3 portal in an obsidian frame carved in where the player lands, with a floor and air
    // on both sides to step out. shortcut: vanilla first looks for open ground nearby; do that when carved portals bother players.
    private fun buildNetherPortal(target: SectorLocation): SectorLocation {
        val x = floor(target.x).toInt().coerceIn(minimumValue = bounds.minX + margin + 1, maximumValue = bounds.maxX - margin - 2)
        val z = floor(target.z).toInt().coerceIn(minimumValue = bounds.minZ + margin + 1, maximumValue = bounds.maxZ - margin - 1)
        val highestY = minOf(a = world.maxHeight, b = world.minHeight + world.logicalHeight) - 10
        val y = floor(target.y).toInt().coerceIn(minimumValue = maxOf(a = world.minHeight + 1, b = PORTAL_MIN_Y), maximumValue = highestY)
        val portal = (Material.NETHER_PORTAL.createBlockData() as Orientable).apply { axis = Axis.X }
        val obsidian = Material.OBSIDIAN.createBlockData()
        val air = Material.AIR.createBlockData()
        for (dx in -1..2) {
            for (dz in -1..1) {
                for (dy in -1..3) {
                    val block = when {
                        dy == -1 -> obsidian
                        dz != 0 -> air
                        dx == -1 || dx == 2 || dy == 3 -> obsidian
                        else -> portal
                    }
                    // Without physics, so a portal block set before its frame is whole does not break.
                    world.getBlockAt(x + dx, y + dy, z + dz).setBlockData(block, false)
                }
            }
        }
        return target.copy(x = x + 1.0, y = y.toDouble(), z = z + 0.5)
    }

    // Vanilla's entry platform: 5×5 obsidian under the arrival, cleared three blocks up.
    private fun buildEndPlatform(target: SectorLocation): SectorLocation {
        val x = floor(target.x).toInt()
        val y = floor(target.y).toInt()
        val z = floor(target.z).toInt()
        for (dx in -END_PLATFORM_RADIUS..END_PLATFORM_RADIUS) {
            for (dz in -END_PLATFORM_RADIUS..END_PLATFORM_RADIUS) {
                for (dy in -1..2) {
                    world.getBlockAt(x + dx, y + dy, z + dz).type = if (dy == -1) Material.OBSIDIAN else Material.AIR
                }
            }
        }
        return target
    }

    // Vanilla lands a player who leaves the main island on top of the gateway home it builds by the outer island. This server never
    // built it, so the same column goes under the arrival: bedrock, the gateway, bedrock.
    private fun buildGatewayHome(target: SectorLocation): SectorLocation {
        val x = floor(target.x).toInt()
        val y = floor(target.y).toInt()
        val z = floor(target.z).toInt()
        val gatewayBlock = world.getBlockAt(x, y - 2, z)
        if (gatewayBlock.type == Material.END_GATEWAY) return target
        world.getBlockAt(x, y - 1, z).type = Material.BEDROCK
        world.getBlockAt(x, y - 3, z).type = Material.BEDROCK
        gatewayBlock.type = Material.END_GATEWAY
        val gateway = gatewayBlock.state as EndGateway
        val home = MainIslandGateway.toward(x = target.x, z = target.z)
        // Exact, onto the bedrock above the main-island gateway, so this server does not load the main island to find a spot.
        gateway.exitLocation = Location(world, home.x.toDouble(), MainIslandGateway.Y + 2.0, home.z.toDouble())
        gateway.isExactTeleport = true
        gateway.update(true)
        return target
    }

    private fun isAwayFromBorders(blockX: Int, blockZ: Int): Boolean =
        blockX in bounds.minX + margin..bounds.maxX - margin && blockZ in bounds.minZ + margin..bounds.maxZ - margin

    // Loads the chunks off the server thread first, so the work there does not generate terrain while the server waits.
    private fun <T> inLoadedChunks(target: SectorLocation, radius: Int, work: (List<Chunk>) -> T): T {
        val blockX = floor(target.x).toInt()
        val blockZ = floor(target.z).toInt()
        val loads = (((blockX - radius) shr 4)..((blockX + radius) shr 4)).flatMap { chunkX ->
            (((blockZ - radius) shr 4)..((blockZ + radius) shr 4)).map { chunkZ -> world.getChunkAtAsync(chunkX, chunkZ) }
        }
        val chunks = loads.map { it.join() }
        return CompletableFuture.supplyAsync({ work(chunks) }, serverThread).join()
    }
}

private fun ChunkSnapshot.isPortal(x: Int, y: Int, z: Int): Boolean = getBlockType(x and 15, y, z and 15) == Material.NETHER_PORTAL
