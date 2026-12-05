package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import io.papermc.paper.event.entity.EntityPortalReadyEvent
import org.bukkit.PortalType
import org.bukkit.World
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPortalEnterEvent

/** Sends players through nether and End portals to the sector the backend finds; no portal leads to another world of this server. */
class PortalListener(
    private val world: World,
    private val transfers: TransferStarter,
    private val transferringPlayers: TransferringPlayers,
) : Listener {

    // Cancelled for every entity, because the other worlds of this server are not part of the network.
    // shortcut: entities other than players never pass a portal; let them through when sectors can hand them over on their own.
    @EventHandler
    fun onNetherPortal(event: EntityPortalReadyEvent): Unit {
        event.isCancelled = true
        val player = event.entity as? Player ?: return
        startTransfer(player = player, cause = TransferCause.NETHER_PORTAL)
    }

    @EventHandler
    fun onEndPortal(event: EntityPortalEnterEvent): Unit {
        if (event.portalType != PortalType.ENDER) return
        event.isCancelled = true
        val player = event.entity as? Player ?: return
        startTransfer(player = player, cause = TransferCause.END_PORTAL)
    }

    // The End portal fires every tick the player stands in it, so a transfer under way is not started again.
    private fun startTransfer(player: Player, cause: TransferCause): Unit {
        if (player.world !== world || transferringPlayers.isTransferring(player.uniqueId)) return
        // shortcut: the portal waits silently for the transfer cooldown; show the cooldown title when players get confused.
        if (transferringPlayers.transferCooldownLeft(player.uniqueId).isPositive()) return
        transfers.start(player = player, from = player.location, to = player.location, cause = cause)
    }
}
