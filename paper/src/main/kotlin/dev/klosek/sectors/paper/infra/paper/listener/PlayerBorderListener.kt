package dev.klosek.sectors.paper.infra.paper.listener

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent
import dev.klosek.sectors.paper.domain.model.BorderSquare
import dev.klosek.sectors.paper.domain.model.SectorBorders
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerTeleportEvent
import org.bukkit.plugin.Plugin

/**
 * Shows each player the world border, or near the edge it overhangs a border of their own flush with that edge.
 * Moves arrive through [onMove] from [PlayerMoveListener], so riding players are covered too. Server thread only.
 */
class PlayerBorderListener(
    private val plugin: Plugin,
    private val world: World,
    private val borders: SectorBorders,
) : Listener {

    // Two comparisons per move; a border goes out only on a move into or out of the zone near the overhung edge.
    fun onMove(player: Player, from: Location, to: Location): Unit {
        val border = borders.borderAt(x = to.x, z = to.z)
        if (border != borders.borderAt(x = from.x, z = from.z)) show(player = player, border = border)
    }

    // A tick later, so it lands after the world border the game sends a joining player.
    @EventHandler(priority = EventPriority.MONITOR)
    fun onJoin(event: PlayerJoinEvent): Unit {
        val player = event.player
        plugin.server.scheduler.runTask(plugin, Runnable { if (player.isOnline) showAt(player = player, location = player.location) })
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onTeleport(event: PlayerTeleportEvent): Unit = showAt(player = event.player, location = event.to)

    // After the respawn, which sends the player the world border again.
    @EventHandler(priority = EventPriority.MONITOR)
    fun onPostRespawn(event: PlayerPostRespawnEvent): Unit = showAt(player = event.player, location = event.respawnedLocation)

    private fun showAt(player: Player, location: Location): Unit {
        if (location.world !== world) return
        show(player = player, border = borders.borderAt(x = location.x, z = location.z))
    }

    private fun show(player: Player, border: BorderSquare): Unit {
        if (border == borders.worldBorder) {
            player.setWorldBorder(null)
            return
        }
        val playerBorder = plugin.server.createWorldBorder()
        playerBorder.setCenter(border.centerX, border.centerZ)
        playerBorder.size = border.size
        player.setWorldBorder(playerBorder)
    }
}
