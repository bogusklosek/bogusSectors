package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import dev.klosek.sectors.paper.domain.model.BorderTriggerZone
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.title.Title
import org.bukkit.Location
import org.bukkit.World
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
private val TRANSFER_COOLDOWN_TITLE: Component = Component.text("Transfer cooldown", NamedTextColor.RED)
// Sent again on every move toward the border, so it fades a moment after the player turns back.
private val TRANSFER_COOLDOWN_TIMES: Title.Times =
    Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofSeconds(1), java.time.Duration.ofMillis(250))

class PlayerMoveListener(
    private val world: World,
    private val bounds: SectorBounds,
    private val borderTriggerZone: BorderTriggerZone,
    private val transfers: TransferStarter,
    private val transferringPlayers: TransferringPlayers,
    private val borderWarnings: BorderWarningListener?,
) : Listener {

    // Runs for every movement packet of every player, so a move far from the borders costs a few comparisons and allocates nothing.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onMove(event: PlayerMoveEvent): Unit = onPlayerMove(player = event.player, from = event.from, to = event.to)

    // A riding player sends vehicle moves instead of player moves. Every moving minecart and boat lands here too, so empty ones leave first.
    @EventHandler(priority = EventPriority.MONITOR)
    fun onVehicleMove(event: VehicleMoveEvent): Unit {
        val vehicle = event.vehicle
        if (vehicle.isEmpty) return
        for (passenger in vehicle.passengers) {
            if (passenger is Player) onPlayerMove(player = passenger, from = event.from, to = event.to)
        }
    }

    // HIGHEST, so MONITOR listeners never see a teleport out of the sector. The backend follows the ray from the current position
    // to the destination, so the player arrives where they teleported to, clamped into the sector found there.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onTeleport(event: PlayerTeleportEvent): Unit {
        val to = event.to
        if (to.world !== world || bounds.contains(blockX = to.blockX, blockZ = to.blockZ)) return
        event.isCancelled = true
        val player = event.player
        val cooldownLeft = transferringPlayers.transferCooldownLeft(player.uniqueId)
        if (cooldownLeft.isPositive()) return showTransferCooldown(player = player, left = cooldownLeft)
        val from = event.from.takeIf { it.world === world } ?: nearestPointInside(to)
        transfers.start(player = player, from = from, to = to)
    }

    private fun onPlayerMove(player: Player, from: Location, to: Location): Unit {
        if (to.world !== world) return
        borderWarnings?.onMove(player = player, from = from, to = to)
        val stepX = borderTriggerZone.stepX(from = from.x, to = to.x)
        val stepZ = borderTriggerZone.stepZ(from = from.z, to = to.z)
        if (stepX == 0 && stepZ == 0) return

        val cooldownLeft = transferringPlayers.transferCooldownLeft(player.uniqueId)
        if (cooldownLeft.isPositive()) {
            (player.vehicle ?: player).velocity = Vector(-stepX * KNOCKBACK_SPEED, KNOCKBACK_LIFT, -stepZ * KNOCKBACK_SPEED)
            showTransferCooldown(player = player, left = cooldownLeft)
            return
        }
        transfers.start(player = player, from = to, to = to.clone().add(stepX.toDouble(), 0.0, stepZ.toDouble()))
    }

    private fun showTransferCooldown(player: Player, left: Duration): Unit {
        val seconds = ceil(left.toDouble(DurationUnit.SECONDS)).toLong()
        player.showTitle(
            Title.title(TRANSFER_COOLDOWN_TITLE, Component.text("${seconds}s left", NamedTextColor.RED), TRANSFER_COOLDOWN_TIMES),
        )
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
