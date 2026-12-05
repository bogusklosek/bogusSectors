package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.paper.application.service.TransferringPlayers
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.ProjectileLaunchEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerArmorStandManipulateEvent
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerItemConsumeEvent

/**
 * Freezes the inventory of a transferring player and keeps them alive: their captured state is already on its way to the
 * next sector, so anything they gave away or dropped here would exist twice.
 */
class TransferLockListener(
    private val transferringPlayers: TransferringPlayers,
) : Listener {

    // HIGHEST, so a plugin that un-cancels one of these events at a lower priority cannot reopen the window.
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onDropItem(event: PlayerDropItemEvent): Unit = cancelIfTransferring(event = event, player = event.player)

    // Also receives CraftItemEvent and InventoryCreativeEvent, which share this event's handler list.
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onInventoryClick(event: InventoryClickEvent): Unit = cancelIfTransferring(event = event, player = event.whoClicked as? Player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onInventoryDrag(event: InventoryDragEvent): Unit = cancelIfTransferring(event = event, player = event.whoClicked as? Player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onInteract(event: PlayerInteractEvent): Unit = cancelIfTransferring(event = event, player = event.player)

    // Also receives PlayerInteractAtEntityEvent, which shares this event's handler list.
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onInteractEntity(event: PlayerInteractEntityEvent): Unit = cancelIfTransferring(event = event, player = event.player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onArmorStandManipulate(event: PlayerArmorStandManipulateEvent): Unit = cancelIfTransferring(event = event, player = event.player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onBlockPlace(event: BlockPlaceEvent): Unit = cancelIfTransferring(event = event, player = event.player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onPickupItem(event: EntityPickupItemEvent): Unit = cancelIfTransferring(event = event, player = event.entity as? Player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onConsumeItem(event: PlayerItemConsumeEvent): Unit = cancelIfTransferring(event = event, player = event.player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onProjectileLaunch(event: ProjectileLaunchEvent): Unit = cancelIfTransferring(event = event, player = event.entity.shooter as? Player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onDamage(event: EntityDamageEvent): Unit = cancelIfTransferring(event = event, player = event.entity as? Player)

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onCommand(event: PlayerCommandPreprocessEvent): Unit = cancelIfTransferring(event = event, player = event.player)

    private fun cancelIfTransferring(event: Cancellable, player: Player?): Unit {
        if (player != null && transferringPlayers.isTransferring(player.uniqueId)) event.isCancelled = true
    }
}
