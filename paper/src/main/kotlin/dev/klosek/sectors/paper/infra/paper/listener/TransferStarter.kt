package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.paper.application.usecase.TransferPlayerUseCase
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.entity.Player
import java.util.concurrent.CompletionException
import java.util.logging.Logger

private val TRANSFER_UNAVAILABLE: Component = Component.text("You cannot cross this border right now. Try again in a moment.")
private val NEXT_SECTOR_FULL: Component = Component.text("The next sector is full. Try again in a moment.")
internal val NO_SECTOR_BEYOND: Component = Component.text("There is no sector beyond this border.")
private val TRANSFER_FAILED: Component = Component.text("Your transfer to the next sector failed. Please rejoin.")

/** Starts transfers for the listeners and tells the player why one did not happen. Server thread only. */
class TransferStarter(
    private val transferPlayer: TransferPlayerUseCase,
    private val logger: Logger,
) {

    fun start(player: Player, from: Location, to: Location, respawn: Boolean = false): Unit {
        // Puts the items on the cursor and in the crafting grid back into the inventory before it is captured.
        player.closeInventory()
        transferPlayer(playerId = player.uniqueId, from = from.toSectorLocation(), to = to.toSectorLocation(), respawn = respawn)
            .whenComplete { result, failure -> reportOutcome(player = player, result = result, failure = failure) }
    }

    // A cancelled transfer says nothing: the plugin that cancelled the capture, a combat tag for example, tells the player why.
    private fun reportOutcome(player: Player, result: TransferResult?, failure: Throwable?): Unit {
        if (!player.isOnline) return
        val cause = failure?.let { (it as? CompletionException)?.cause ?: it }
        when {
            cause == null -> (result as? TransferResult.Refused)?.let { refusalMessage(it.reason) }?.let { player.sendActionBar(it) }
            cause is TransferNotSentException -> player.sendActionBar(TRANSFER_UNAVAILABLE)
            else -> {
                logger.warning("Transfer of ${player.uniqueId} ended with an unknown outcome: $cause")
                player.kick(TRANSFER_FAILED)
            }
        }
    }

    private fun refusalMessage(reason: TransferRefusedReason): Component? =
        when (reason) {
            TransferRefusedReason.TRANSFER_COOLDOWN, TransferRefusedReason.ALREADY_TRANSFERRING -> null
            TransferRefusedReason.FULL -> NEXT_SECTOR_FULL
            TransferRefusedReason.UNKNOWN_SECTOR -> NO_SECTOR_BEYOND
            TransferRefusedReason.SECTOR_OFFLINE,
            TransferRefusedReason.PROXY_OFFLINE,
            TransferRefusedReason.ALREADY_IN_SECTOR,
            TransferRefusedReason.PLAYER_NOT_FOUND,
            TransferRefusedReason.PLAYER_OFFLINE,
            -> TRANSFER_UNAVAILABLE
        }
}

private fun Location.toSectorLocation(): SectorLocation = SectorLocation(x = x, y = y, z = z, yaw = yaw, pitch = pitch)
