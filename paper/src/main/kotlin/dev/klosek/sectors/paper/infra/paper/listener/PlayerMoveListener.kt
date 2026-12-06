package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.paper.application.service.ActiveSectors
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import dev.klosek.sectors.paper.domain.model.BorderTriggerZone
import dev.klosek.sectors.paper.infra.config.MessageSettings
import dev.klosek.sectors.paper.infra.config.toComponent
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.title.Title
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerMoveEvent
import org.bukkit.event.player.PlayerTeleportEvent
import org.bukkit.event.vehicle.VehicleMoveEvent
import org.bukkit.util.Vector
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.DurationUnit

private const val KNOCKBACK_SPEED = 0.6
private const val KNOCKBACK_LIFT = 0.2
// Sent again on every move toward the border, so it fades a moment after the player turns back.
private val TRANSFER_COOLDOWN_TIMES: Title.Times =
    Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofSeconds(1), java.time.Duration.ofMillis(250))

class PlayerMoveListener(
    private val world: World,
    private val bounds: SectorBounds,
    private val borderTriggerZone: BorderTriggerZone,
    private val activeSectors: ActiveSectors,
    private val transfers: TransferStarter,
    private val transferringPlayers: TransferringPlayers,
    private val borderWarnings: BorderWarningListener?,
    private val playerBorders: PlayerBorderListener,
    private val messages: MessageSettings,
) : Listener {
    private val noSectorBeyond = messages.noSectorBeyond.toComponent()
    private val noSectorThere = messages.noSectorThere.toComponent()
    private val transferCooldownTitle = messages.transferCooldownTitle.toComponent()

    // HIGH, so the MONITOR handlers never see the move. Where a sector lies beyond, the trigger band transfers the player before the edge.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onLeaveSector(event: PlayerMoveEvent): Unit {
        if (!leavesIntoNoSector(from = event.from, to = event.to)) return
        event.isCancelled = true
        event.player.sendActionBar(noSectorBeyond)
    }

    // Runs for every movement packet of every player, so a move far from the borders costs a few comparisons and allocates nothing.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onMove(event: PlayerMoveEvent): Unit = onPlayerMove(player = event.player, from = event.from, to = event.to)

    // A riding player sends vehicle moves instead of player moves. Every moving minecart and boat lands here too, so empty ones leave first.
    @EventHandler(priority = EventPriority.MONITOR)
    fun onVehicleMove(event: VehicleMoveEvent): Unit {
        val vehicle = event.vehicle
        if (vehicle.isEmpty) return
        if (leavesIntoNoSector(from = event.from, to = event.to)) return pushBackInside(vehicle = vehicle, location = event.to)
        for (passenger in vehicle.passengers) {
            if (passenger is Player) onPlayerMove(player = passenger, from = event.from, to = event.to)
        }
    }

    // HIGHEST, so MONITOR listeners never see a teleport out of the sector. The backend follows the ray from the current position
    // to the destination, so the player arrives where they teleported to, clamped into the sector found there.
    // An End gateway leading out of the sector goes the same way, to the sector holding its exit.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onTeleport(event: PlayerTeleportEvent): Unit {
        val to = event.to
        if (to.world !== world || bounds.contains(blockX = to.blockX, blockZ = to.blockZ)) return
        event.isCancelled = true
        val player = event.player
        val cause = if (event.cause == PlayerTeleportEvent.TeleportCause.END_GATEWAY) TransferCause.END_GATEWAY else TransferCause.MOVE
        if (!activeSectors.hasSectorAt(blockX = to.blockX, blockZ = to.blockZ)) {
            return player.sendActionBar(if (cause == TransferCause.MOVE) noSectorBeyond else noSectorThere)
        }
        val cooldownLeft = transferringPlayers.transferCooldownLeft(player.uniqueId)
        if (cooldownLeft.isPositive()) return showTransferCooldown(player = player, left = cooldownLeft)
        val from = event.from.takeIf { it.world === world } ?: nearestPointInside(to)
        transfers.start(player = player, from = from, to = to, cause = cause)
    }

    private fun onPlayerMove(player: Player, from: Location, to: Location): Unit {
        if (to.world !== world) return
        borderWarnings?.onMove(player = player, from = from, to = to)
        playerBorders.onMove(player = player, from = from, to = to)
        var stepX = borderTriggerZone.stepX(from = from.x, to = to.x)
        var stepZ = borderTriggerZone.stepZ(from = from.z, to = to.z)
        if (stepX == 0 && stepZ == 0) return
        // An edge with no sector beyond is a wall, so stepping toward it must not capture the player and ask the backend for nothing.
        val blockX = to.blockX.coerceIn(minimumValue = bounds.minX, maximumValue = bounds.maxX)
        val blockZ = to.blockZ.coerceIn(minimumValue = bounds.minZ, maximumValue = bounds.maxZ)
        if (stepX != 0 && !activeSectors.hasSectorAt(blockX = borderTriggerZone.beyondX(stepX), blockZ = blockZ)) stepX = 0
        if (stepZ != 0 && !activeSectors.hasSectorAt(blockX = blockX, blockZ = borderTriggerZone.beyondZ(stepZ))) stepZ = 0
        if (stepX == 0 && stepZ == 0) return

        val cooldownLeft = transferringPlayers.transferCooldownLeft(player.uniqueId)
        if (cooldownLeft.isPositive()) {
            (player.vehicle ?: player).velocity = Vector(-stepX * KNOCKBACK_SPEED, KNOCKBACK_LIFT, -stepZ * KNOCKBACK_SPEED)
            showTransferCooldown(player = player, left = cooldownLeft)
            return
        }
        transfers.start(player = player, from = to, to = to.clone().add(stepX.toDouble(), 0.0, stepZ.toDouble()))
    }

    // Only a move from inside, so a player who is already outside (a changed config) can still walk back.
    private fun leavesIntoNoSector(from: Location, to: Location): Boolean =
        to.world === world &&
            bounds.contains(blockX = from.blockX, blockZ = from.blockZ) &&
            !bounds.contains(blockX = to.blockX, blockZ = to.blockZ) &&
            !activeSectors.hasSectorAt(blockX = to.blockX, blockZ = to.blockZ)

    // A vehicle move cannot be cancelled, so the vehicle is pushed back over the edge it crossed.
    private fun pushBackInside(vehicle: Entity, location: Location): Unit {
        val pushX = when {
            location.blockX > bounds.maxX -> -1.0
            location.blockX < bounds.minX -> 1.0
            else -> 0.0
        }
        val pushZ = when {
            location.blockZ > bounds.maxZ -> -1.0
            location.blockZ < bounds.minZ -> 1.0
            else -> 0.0
        }
        vehicle.velocity = Vector(pushX * KNOCKBACK_SPEED, KNOCKBACK_LIFT, pushZ * KNOCKBACK_SPEED)
        vehicle.passengers.filterIsInstance<Player>().forEach { it.sendActionBar(noSectorBeyond) }
    }

    private fun showTransferCooldown(player: Player, left: Duration): Unit {
        val seconds = ceil(left.toDouble(DurationUnit.SECONDS)).toLong()
        val subtitle = messages.transferCooldownSubtitle.toComponent(Placeholder.unparsed("seconds", seconds.toString()))
        player.showTitle(Title.title(transferCooldownTitle, subtitle, TRANSFER_COOLDOWN_TIMES))
    }

    // Bounds are inclusive blocks, so the centre of the edge block is the nearest point that still lies inside.
    private fun nearestPointInside(location: Location): Location =
        Location(
            world,
            location.x.coerceIn(minimumValue = bounds.minX + 0.5, maximumValue = bounds.maxX + 0.5),
            location.y,
            location.z.coerceIn(minimumValue = bounds.minZ + 0.5, maximumValue = bounds.maxZ + 0.5),
        )
}
