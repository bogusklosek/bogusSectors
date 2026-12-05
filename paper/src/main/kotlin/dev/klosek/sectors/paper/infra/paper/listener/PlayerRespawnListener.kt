package dev.klosek.sectors.paper.infra.paper.listener

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent
import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent
import dev.klosek.sectors.paper.infra.paper.adapter.RemoteRespawnPoints
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerRespawnEvent

/** Respawns a player at their bed, on this sector or on the one that holds it, and at the sector spawn when they have none. */
class PlayerRespawnListener(
    private val world: World,
    private val sectorSpawn: Location,
    private val remoteRespawnPoints: RemoteRespawnPoints,
    private val transfers: TransferStarter,
) : Listener {

    // A respawn point set or cleared here replaces the one on another sector.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onSetSpawn(event: PlayerSetSpawnEvent): Unit = remoteRespawnPoints.set(player = event.player, point = null)

    // The world spawn may lie on another sector. LOWEST, so a spawn plugin can still move the respawn.
    @EventHandler(priority = EventPriority.LOWEST)
    fun onRespawn(event: PlayerRespawnEvent): Unit {
        if (event.player.getRespawnLocation(false) == null || event.isMissingRespawnBlock) event.respawnLocation = sectorSpawn.clone()
    }

    @EventHandler
    fun onPostRespawn(event: PlayerPostRespawnEvent): Unit {
        val player = event.player
        val point = remoteRespawnPoints.get(player) ?: return
        if (player.world !== world) return
        transfers.start(
            player = player,
            from = player.location,
            to = Location(world, point.x, point.y, point.z, point.yaw, 0f),
            respawn = true,
        )
    }
}
