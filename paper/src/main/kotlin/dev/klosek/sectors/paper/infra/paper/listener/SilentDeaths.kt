package dev.klosek.sectors.paper.infra.paper.listener

import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import java.util.UUID

class SilentDeaths : Listener {

    // Server thread only. Holds the players killed by kill() while their death event runs.
    private val killing = HashSet<UUID>()

    /** Kills [player] without a death message, drops or experience, for a state that was captured while the player was dead. */
    fun kill(player: Player): Unit {
        killing.add(player.uniqueId)
        try {
            player.health = 0.0
        } finally {
            killing.remove(player.uniqueId)
        }
    }

    // The applied state already is the state after the first death, so nothing may drop or be announced again.
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onDeath(event: PlayerDeathEvent): Unit {
        if (event.player.uniqueId !in killing) return
        event.deathMessage(null)
        event.keepInventory = true
        event.drops.clear()
        event.droppedExp = 0
    }
}
