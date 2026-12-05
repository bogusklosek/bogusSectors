package dev.klosek.sectors.velocity.infra.velocity.listener

import com.velocitypowered.api.event.Subscribe
import com.velocitypowered.api.event.player.KickedFromServerEvent
import net.kyori.adventure.text.Component

private val DISCONNECTED: Component = Component.text("You were disconnected from your sector.")

/**
 * Disconnects a player whom a sector kicked. A fallback server would take them without asking the backend which sector owns
 * them, and a sector kicks a player whose transfer outcome is unknown precisely so that only the backend routes them next.
 */
class SectorKickListener {
    @Subscribe
    fun onKicked(event: KickedFromServerEvent): Unit {
        // A refused connection attempt leaves the player on the sector they are on, which is what a refused transfer needs.
        if (event.kickedDuringServerConnect()) return
        event.result = KickedFromServerEvent.DisconnectPlayer.create(event.serverKickReason.orElse(DISCONNECTED))
    }
}
