package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.sector.PlayerJoinRequest
import dev.klosek.sectors.common.sector.PlayerJoinResponse
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.paper.application.service.PlayerDataStore
import dev.klosek.sectors.paper.application.service.PlayerStateSaves
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import dev.klosek.sectors.paper.application.usecase.CapturePlayerStateUseCase
import dev.klosek.sectors.paper.application.usecase.SynchronizePlayerStateUseCase
import dev.klosek.sectors.paper.domain.exception.PlayerStateTooLargeException
import dev.klosek.sectors.paper.domain.repository.TransferEntityGateway
import dev.klosek.sectors.paper.infra.paper.adapter.PortalArrivals
import dev.klosek.sectors.paper.infra.paper.api.PaperArrivals
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.AsyncPlayerPreLoginEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger
import kotlin.time.Duration.Companion.milliseconds

private val STATE_LOAD_FAILED: Component = Component.text("Your player data could not be loaded. Try again in a moment.")
private val PREVIOUS_STATE_UNSAVED: Component = Component.text("Your data from your last visit is still being saved. Try again in a moment.")
// Standing in the portal keeps renewing it, so as in vanilla the player steps out before the portal takes them back.
private const val ARRIVAL_PORTAL_COOLDOWN_TICKS = 20

class PlayerSessionListener(
    private val world: World,
    private val worldType: WorldType,
    private val sectorSpawn: Location,
    private val portalArrivals: PortalArrivals,
    private val capturePlayerState: CapturePlayerStateUseCase,
    private val synchronizePlayerState: SynchronizePlayerStateUseCase,
    private val playerStateSaves: PlayerStateSaves,
    private val transferringPlayers: TransferringPlayers,
    private val transferEntities: TransferEntityGateway,
    private val playerData: PlayerDataStore,
    private val arrivals: PaperArrivals,
    private val client: BackendClient,
    private val logger: Logger,
) : Listener {

    // Set or cleared on every login, so a login that never reached the join cannot leave its answer to the next one.
    private val joinResponses = ConcurrentHashMap<UUID, PlayerJoinResponse>()

    // Server thread only. A player whose stored state was not applied is never saved, so a failed load cannot overwrite it.
    private val loadedPlayers = HashSet<UUID>()

    // AsyncPlayerPreLoginEvent runs off the main thread and the login waits for it, so blocking on the backend here is safe.
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onPreLogin(event: AsyncPlayerPreLoginEvent): Unit {
        if (event.loginResult != AsyncPlayerPreLoginEvent.Result.ALLOWED) return
        // Otherwise the join below would load the state from before the player's last visit here.
        if (!playerStateSaves.deliverUnanswered(event.uniqueId).join()) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, PREVIOUS_STATE_UNSAVED)
            return
        }
        val response = try {
            client.request(PlayerJoinRequest(event.uniqueId)).join()
        } catch (exception: CompletionException) {
            logger.warning("Join request failed for ${event.uniqueId}: ${exception.cause}")
            null
        }
        if (response == null || !response.accepted) {
            joinResponses.remove(event.uniqueId)
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("This sector cannot take you right now. Try again in a moment."))
            return
        }
        joinResponses[event.uniqueId] = withPortalArrival(response)
    }

    @EventHandler
    fun onSpawnLocation(event: AsyncPlayerSpawnLocationEvent): Unit {
        val playerId = event.connection.profile.id ?: return
        val response = joinResponses[playerId] ?: return
        val target = response.targetLocation
        if (target != null) {
            event.spawnLocation = Location(world, target.x, target.y, target.z, target.yaw, target.pitch)
        } else if (event.isNewPlayer || response.state == null) {
            // Otherwise a first join would start at the world spawn, which may lie on another sector.
            event.spawnLocation = sectorSpawn.clone()
        }
    }

    // LOWEST, so other plugins see the player with the state the backend stored.
    @EventHandler(priority = EventPriority.LOWEST)
    fun onJoin(event: PlayerJoinEvent): Unit {
        val player = event.player
        val response = joinResponses.remove(player.uniqueId)
        val state = response?.state
        // Before the state, so the listeners of its apply event can read the data as well.
        playerData.load(playerId = player.uniqueId, stored = state?.extensions.orEmpty())
        try {
            if (state != null) synchronizePlayerState(state)
        } catch (exception: RuntimeException) {
            logger.warning("Could not apply the stored state of ${player.uniqueId}: $exception")
            player.kick(STATE_LOAD_FAILED)
            return
        }
        loadedPlayers.add(player.uniqueId)
        if (response == null) return
        transferringPlayers.startTransferCooldown(playerId = player.uniqueId, duration = response.transferCooldownMillis.milliseconds)
        if (response.arrival == TransferCause.NETHER_PORTAL) player.portalCooldown = ARRIVAL_PORTAL_COOLDOWN_TICKS
        val leftTheEnd = response.arrival == TransferCause.END_PORTAL && worldType != WorldType.THE_END
        if (leftTheEnd && !player.hasSeenWinScreen()) {
            // showWinScreen only sends the credits, so the server must remember they were seen.
            player.showWinScreen()
            player.setHasSeenWinScreen(true)
        }
        // Like a respawn, the way out of the End lands on the bed block; the server finds the free spot beside it, or there is no bed any more.
        if (response.arrival == TransferCause.RESPAWN || leftTheEnd) player.teleport(player.respawnLocation ?: sectorSpawn)
        transferEntities.attach(playerId = player.uniqueId, entities = response.entities)
        arrivals.arrive(player = player, response = response)
    }

    // Saved even after a transfer: the backend takes the save only while this sector still owns the player.
    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent): Unit {
        val playerId = event.player.uniqueId
        val leftMidTransfer = transferringPlayers.forget(playerId)
        if (loadedPlayers.remove(playerId)) save(playerId = playerId, rejectionExpected = leftMidTransfer)
        playerData.forget(playerId)
    }

    /** Must run on the server thread, because it captures every online player. */
    fun saveAll(): CompletableFuture<Void> {
        val retries = playerStateSaves.retryUnanswered()
        val saves = loadedPlayers.map { save(playerId = it, rejectionExpected = transferringPlayers.isTransferring(it)) }
        return CompletableFuture.allOf(retries, *saves.toTypedArray())
    }

    /** Saves the loaded players whose id falls into [slot] of [slots], so every player is saved once per [slots] calls. */
    fun autosave(slot: Int, slots: Int): Unit {
        // A copy, because a plugin listening to the capture may kick the player and so change loadedPlayers.
        val due = loadedPlayers.filter { Math.floorMod(it.hashCode(), slots) == slot && !transferringPlayers.isTransferring(it) }
        due.forEach { save(playerId = it, rejectionExpected = false) }
    }

    // Runs in onPreLogin, off the server thread, where waiting for the chunks and blocks of the arrival is safe.
    private fun withPortalArrival(response: PlayerJoinResponse): PlayerJoinResponse {
        val arrival = response.arrival ?: return response
        val target = response.targetLocation ?: return response
        val landing = try {
            portalArrivals.prepare(arrival = arrival, target = target)
        } catch (exception: RuntimeException) {
            logger.warning("Could not ready the $arrival arrival at $target: $exception")
            target
        }
        return response.copy(targetLocation = landing)
    }

    private fun save(playerId: UUID, rejectionExpected: Boolean): CompletableFuture<*> {
        val state = try {
            capturePlayerState(playerId)
        } catch (exception: RuntimeException) {
            logger.warning("Skipped saving the state of $playerId: $exception")
            return CompletableFuture.completedFuture(null)
        }

        return playerStateSaves.save(state).handle { saved, failure ->
            val cause = failure?.let { (it as? CompletionException)?.cause ?: it }
            when {
                cause is PlayerStateTooLargeException -> logger.severe("The state of $playerId is lost: ${cause.message}: ${cause.cause}")
                cause != null -> logger.warning("Saving the state of $playerId failed, retrying until the backend answers: $cause")
                !saved && !rejectionExpected -> logger.warning("backend rejected the save of $playerId: this sector no longer owns the player")
            }
        }
    }
}
