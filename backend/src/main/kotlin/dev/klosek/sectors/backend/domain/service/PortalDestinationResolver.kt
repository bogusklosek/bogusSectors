package dev.klosek.sectors.backend.domain.service

import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.model.TransferDestination
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.sector.SectorRespawnPoint
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.SectorLocation
import kotlin.math.floor

// Vanilla scales horizontal distances by 8 between the overworld and the nether.
private const val NETHER_SCALE = 8.0
// Vanilla's obsidian platform beside the End's main island, where every entry into the End lands.
private val END_ENTRY = SectorLocation(x = 100.5, y = 49.0, z = 0.5, yaw = 90.0f, pitch = 0.0f)

/** Finds where a portal, a respawn or another plugin's teleport takes a player: a point looked up in one world, not a line walked across borders. */
class PortalDestinationResolver(
    private val sectors: SectorRepository,
    private val spawns: SpawnSectorSelector,
) {
    /** [from] scaled into the other of the overworld and the nether; null from the End. */
    fun netherPortal(source: SectorDescriptor, from: SectorLocation): TransferDestination? =
        when (source.world) {
            WorldType.OVERWORLD -> pointIn(world = WorldType.NETHER, location = from.copy(x = from.x / NETHER_SCALE, z = from.z / NETHER_SCALE))
            WorldType.NETHER -> pointIn(world = WorldType.OVERWORLD, location = from.copy(x = from.x * NETHER_SCALE, z = from.z * NETHER_SCALE))
            WorldType.THE_END -> null
        }

    /** Into the End, the main island; out of the End, the player's respawn point, as after a death. */
    fun endPortal(source: SectorDescriptor, respawnPoint: SectorRespawnPoint?): TransferDestination? =
        if (source.world == WorldType.THE_END) {
            respawn(source = source, respawnPoint = respawnPoint)
        } else {
            pointIn(world = WorldType.THE_END, location = END_ENTRY)
        }

    /** The sector of the source's world holding [exit], where the gateway leads. */
    fun endGateway(source: SectorDescriptor, exit: SectorLocation): TransferDestination? = pointIn(world = source.world, location = exit)

    /**
     * The sector holding [respawnPoint], or the least loaded spawn sector when there is none.
     * A point on [source] goes to a spawn sector too: the source respawns a player at its own point unless the bed or anchor is gone.
     */
    fun respawn(source: SectorDescriptor, respawnPoint: SectorRespawnPoint?): TransferDestination? {
        val atPoint = respawnPoint?.let { pointIn(world = it.world, location = it.toSectorLocation()) }
        if (atPoint != null && atPoint.sector.descriptor.id != source.id) return atPoint
        val spawn = spawns.leastLoaded() ?: return null
        return TransferDestination(sector = spawn, location = spawn.descriptor.spawn.toSectorLocation())
    }

    /** The sector of [world] holding [location], arrived at the nearest point outside its trigger zone. */
    fun pointIn(world: WorldType, location: SectorLocation): TransferDestination? {
        val blockX = floor(location.x).toInt()
        val blockZ = floor(location.z).toInt()
        val sector = sectors.findAll().firstOrNull { sector ->
            sector.descriptor.world == world && sector.descriptor.bounds.contains(blockX = blockX, blockZ = blockZ)
        } ?: return null
        return TransferDestination(sector = sector, location = sector.descriptor.arrivalPointFor(location))
    }
}

private fun SectorRespawnPoint.toSectorLocation(): SectorLocation = SectorLocation(x = x, y = y, z = z, yaw = yaw, pitch = 0.0f)

// Spawn points are block coordinates, so the player stands in the middle of the block.
private fun SpawnPoint.toSectorLocation(): SectorLocation =
    SectorLocation(x = x + 0.5, y = y.toDouble(), z = z + 0.5, yaw = yaw.toFloat(), pitch = pitch.toFloat())
