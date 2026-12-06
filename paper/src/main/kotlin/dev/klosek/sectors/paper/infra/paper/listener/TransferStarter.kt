package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.paper.application.usecase.TransferPlayerUseCase
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.entity.Player
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.logging.Logger

private val TRANSFER_UNAVAILABLE: Component = Component.text("You cannot cross this border right now. Try again in a moment.")
private val NEXT_SECTOR_FULL: Component = Component.text("The next sector is full. Try again in a moment.")
internal val NO_SECTOR_BEYOND: Component = Component.text("There is no sector beyond this border.")
internal val NO_SECTOR_THERE: Component = Component.text("There is no sector where this leads.")
private val TRANSFER_FAILED: Component = Component.text("Your transfer to the next sector failed. Please rejoin.")

/** Starts transfers for the listeners and the API and tells the player why one did not happen. Server thread only. */
class TransferStarter(
    private val transferPlayer: TransferPlayerUseCase,
    private val logger: Logger,
) {

    /** The returned future completes on the server thread, after the player was told the outcome. */
    fun start(player: Player, from: Location, to: Location, cause: TransferCause = TransferCause.MOVE): CompletableFuture<TransferResult> =
        send(player = player, from = from.toSectorLocation(), to = to.toSectorLocation(), cause = cause, targetWorld = null, arrivalAction = null)

    /** Sends [player] to the sector of [world] holding [to], wherever that sector lies; that sector runs [arrivalAction] on them. */
    fun startTo(player: Player, world: WorldType, to: SectorLocation, arrivalAction: ArrivalAction?): CompletableFuture<TransferResult> =
        send(
            player = player,
            from = player.location.toSectorLocation(),
            to = to,
            cause = TransferCause.PLUGIN,
            targetWorld = world,
            arrivalAction = arrivalAction,
        )

    private fun send(
        player: Player,
        from: SectorLocation,
        to: SectorLocation,
        cause: TransferCause,
        targetWorld: WorldType?,
        arrivalAction: ArrivalAction?,
    ): CompletableFuture<TransferResult> {
        // Puts the items on the cursor and in the crafting grid back into the inventory before it is captured.
        player.closeInventory()
        return transferPlayer(
            playerId = player.uniqueId,
            from = from,
            to = to,
            cause = cause,
            targetWorld = targetWorld,
            arrivalAction = arrivalAction,
        )
            .whenComplete { result, failure -> reportOutcome(player = player, result = result, failure = failure, cause = cause) }
    }

    // A cancelled transfer says nothing: the plugin that cancelled the departure, a combat tag for example, tells the player why.
    private fun reportOutcome(player: Player, result: TransferResult?, failure: Throwable?, cause: TransferCause): Unit {
        if (!player.isOnline) return
        val failureCause = failure?.let { (it as? CompletionException)?.cause ?: it }
        when {
            failureCause == null -> (result as? TransferResult.Refused)?.let { refusalMessage(it.reason, cause) }?.let { player.sendActionBar(it) }
            failureCause is TransferNotSentException -> player.sendActionBar(TRANSFER_UNAVAILABLE)
            else -> {
                logger.warning("Transfer of ${player.uniqueId} ended with an unknown outcome: $failureCause")
                player.kick(TRANSFER_FAILED)
            }
        }
    }

    private fun refusalMessage(reason: TransferRefusedReason, cause: TransferCause): Component? =
        when (reason) {
            TransferRefusedReason.TRANSFER_COOLDOWN, TransferRefusedReason.ALREADY_TRANSFERRING -> null
            TransferRefusedReason.FULL -> NEXT_SECTOR_FULL
            TransferRefusedReason.UNKNOWN_SECTOR -> if (cause == TransferCause.MOVE) NO_SECTOR_BEYOND else NO_SECTOR_THERE
            TransferRefusedReason.SECTOR_OFFLINE,
            TransferRefusedReason.PROXY_OFFLINE,
            TransferRefusedReason.ALREADY_IN_SECTOR,
            TransferRefusedReason.PLAYER_NOT_FOUND,
            TransferRefusedReason.PLAYER_OFFLINE,
            TransferRefusedReason.STORAGE_UNAVAILABLE,
            -> TRANSFER_UNAVAILABLE
        }
}

private fun Location.toSectorLocation(): SectorLocation = SectorLocation(x = x, y = y, z = z, yaw = yaw, pitch = pitch)
