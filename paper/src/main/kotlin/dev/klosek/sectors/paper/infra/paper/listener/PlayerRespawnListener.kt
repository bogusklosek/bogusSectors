package dev.klosek.sectors.paper.infra.paper.listener

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent
import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.paper.infra.paper.adapter.RemoteRespawnPoints
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerRespawnEvent

/**
 * Respawns a player at their bed or anchor, on this sector or on the one that holds it. Without one they respawn at the sector
 * spawn, or on a spawn sector when this sector is in the nether or the End.
 */
class PlayerRespawnListener(
    private val world: World,
    private val worldType: WorldType,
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
        if (player.world !== world || event.isBedSpawn || event.isAnchorSpawn) return
        // The nether and the End have no spawn of their own, so there a player without a respawn point goes back to a spawn sector.
        if (worldType == WorldType.OVERWORLD && remoteRespawnPoints.get(player) == null) return
        // The backend takes the target from the respawn point in the captured state.
        transfers.start(player = player, from = player.location, to = player.location, cause = TransferCause.RESPAWN)
    }
}
