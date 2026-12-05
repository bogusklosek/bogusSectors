package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.paper.application.service.NeighborSectors
import dev.klosek.sectors.paper.domain.model.BorderTriggerZone
import dev.klosek.sectors.paper.infra.config.BorderWarningSettings
import dev.klosek.sectors.paper.infra.config.BorderWarningType
import dev.klosek.sectors.paper.infra.config.bossBarColor
import dev.klosek.sectors.paper.infra.config.bossBarOverlay
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.player.PlayerTeleportEvent
import java.util.UUID
import kotlin.math.ceil

/**
 * Shows a player near a border how many blocks are left before they cross into the next sector. Server thread only.
 * Moves arrive through [onMove] from [PlayerMoveListener], so every move passes through a single handler.
 */
class BorderWarningListener(
    private val triggerZone: BorderTriggerZone,
    private val neighborSectors: NeighborSectors,
    settings: BorderWarningSettings,
) : Listener {
    private val distance = settings.distance
    private val maxBlocks = ceil(distance).toInt()
    private val type = settings.type
    private val bossBarColor = settings.bossBarColor()
    private val bossBarOverlay = settings.bossBarOverlay()
    private val template = settings.message.replace("{blocks}", "<blocks>").replace("{sector}", "<sector>")

    // Rendered once per sector and block count, then shared by every player.
    private val messages = HashMap<String, Array<Component?>>()
    private val shown = HashMap<UUID, ShownWarning>()

    // A move that starts and ends far from every border cannot change a warning: a few subtractions, no lookup, no allocation.
    fun onMove(player: Player, from: Location, to: Location): Unit {
        if (isFarFromBorders(to) && isFarFromBorders(from)) return
        update(player = player, location = to)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onTeleport(event: PlayerTeleportEvent): Unit = update(player = event.player, location = event.to)

    @EventHandler(priority = EventPriority.MONITOR)
    fun onRespawn(event: PlayerRespawnEvent): Unit = update(player = event.player, location = event.respawnLocation)

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent): Unit = hide(event.player)

    /** The client fades an action bar out after about three seconds, so a player standing still needs it sent again. */
    fun resendActionBars(): Unit {
        for (warning in shown.values) {
            if (warning.bossBar == null) warning.player.sendActionBar(warning.message)
        }
    }

    private fun isFarFromBorders(location: Location): Boolean =
        triggerZone.blocksToNearestBand(x = location.x, z = location.z) > distance

    private fun update(player: Player, location: Location): Unit {
        val approach = triggerZone.nearestApproach(x = location.x, z = location.z, within = distance)
        val sector = approach?.let { neighborSectors.nameAt(blockX = it.beyondX, blockZ = it.beyondZ) }
        if (approach == null || sector == null) return hide(player)

        val blocks = ceil(approach.blocksLeft).toInt().coerceIn(minimumValue = 0, maximumValue = maxBlocks)
        val previous = shown[player.uniqueId]
        if (previous != null && previous.blocks == blocks && previous.sector == sector) return

        val message = messageFor(sector = sector, blocks = blocks)
        val bossBar = when (type) {
            BorderWarningType.BOSSBAR -> showBossBar(player = player, current = previous?.bossBar, message = message, blocks = blocks)
            BorderWarningType.ACTIONBAR -> {
                player.sendActionBar(message)
                null
            }
        }
        shown[player.uniqueId] = ShownWarning(player = player, sector = sector, blocks = blocks, message = message, bossBar = bossBar)
    }

    private fun showBossBar(player: Player, current: BossBar?, message: Component, blocks: Int): BossBar {
        val progress = if (maxBlocks == 0) 0f else blocks.toFloat() / maxBlocks
        if (current != null) return current.name(message).progress(progress)
        return BossBar.bossBar(message, progress, bossBarColor, bossBarOverlay).also { player.showBossBar(it) }
    }

    private fun hide(player: Player): Unit {
        val warning = shown.remove(player.uniqueId) ?: return
        if (warning.bossBar != null) player.hideBossBar(warning.bossBar) else player.sendActionBar(Component.empty())
    }

    private fun messageFor(sector: String, blocks: Int): Component {
        val bySector = messages.getOrPut(sector) { arrayOfNulls(maxBlocks + 1) }
        return bySector[blocks] ?: MiniMessage.miniMessage().deserialize(
            template,
            Placeholder.unparsed("blocks", blocks.toString()),
            Placeholder.unparsed("sector", sector),
        ).also { bySector[blocks] = it }
    }

    private class ShownWarning(
        val player: Player,
        val sector: String,
        val blocks: Int,
        val message: Component,
        val bossBar: BossBar?,
    )
}
