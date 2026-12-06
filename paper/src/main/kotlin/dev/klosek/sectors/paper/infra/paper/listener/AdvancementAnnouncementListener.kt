package dev.klosek.sectors.paper.infra.paper.listener

import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerAdvancementDoneEvent
import java.util.UUID

/** Keeps the chat quiet while a stored advancement is restored: awarding one would announce it to everyone as if it were just earned. */
class AdvancementAnnouncementListener : Listener {

    // Server thread only.
    private val silencedPlayers = HashSet<UUID>()

    fun withoutAnnouncements(player: Player, action: () -> Unit): Unit {
        silencedPlayers.add(player.uniqueId)
        try {
            action()
        } finally {
            silencedPlayers.remove(player.uniqueId)
        }
    }

    // HIGHEST, so a plugin that sets its own message at a lower priority cannot bring the announcement back.
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onAdvancementDone(event: PlayerAdvancementDoneEvent): Unit {
        if (event.player.uniqueId in silencedPlayers) event.message(null)
    }
}
