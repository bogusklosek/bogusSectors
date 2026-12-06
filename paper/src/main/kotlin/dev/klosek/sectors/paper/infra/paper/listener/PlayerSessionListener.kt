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
import dev.klosek.sectors.paper.infra.config.MessageSettings
import dev.klosek.sectors.paper.infra.config.toComponent
import dev.klosek.sectors.paper.infra.paper.adapter.PortalArrivals
import dev.klosek.sectors.paper.infra.paper.adapter.RemoteRespawnPoints
import dev.klosek.sectors.paper.infra.paper.api.PaperArrivals
import io.papermc.paper.ban.BanListType
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.Server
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

// Standing in the portal keeps renewing it, so as in vanilla the player steps out before the portal takes them back.
private const val ARRIVAL_PORTAL_COOLDOWN_TICKS = 20

private data class LoginRefusal(
    val result: AsyncPlayerPreLoginEvent.Result,
    val message: Component,
)

class PlayerSessionListener(
    private val server: Server,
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
    private val remoteRespawnPoints: RemoteRespawnPoints,
    private val arrivals: PaperArrivals,
    private val welcomeTitles: WelcomeTitles?,
    private val client: BackendClient,
    messages: MessageSettings,
    private val logger: Logger,
) : Listener {
    private val playerStateLoadFailed = messages.playerStateLoadFailed.toComponent()
    private val previousStateUnsaved = messages.previousStateUnsaved.toComponent()
    private val sectorCannotTakeYou = messages.sectorCannotTakeYou.toComponent()

    // Set or cleared on every login, so a login that never reached the join cannot leave its answer to the next one.
    private val joinResponses = ConcurrentHashMap<UUID, PlayerJoinResponse>()

    // Server thread only. A player whose stored state was not applied is never saved, so a failed load cannot overwrite it.
    private val loadedPlayers = HashSet<UUID>()

    // AsyncPlayerPreLoginEvent runs off the main thread and the login waits for it, so blocking on the backend here is safe.
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onPreLogin(event: AsyncPlayerPreLoginEvent): Unit {
        if (event.loginResult != AsyncPlayerPreLoginEvent.Result.ALLOWED) return
        // Paper runs these checks only after the join below has claimed the player, so a refused player would stay claimed.
        val refusal = refusalOf(event)
        if (refusal != null) {
            event.disallow(refusal.result, refusal.message)
            return
        }
        // Otherwise the join below would load the state from before the player's last visit here.
        if (!playerStateSaves.deliverUnanswered(event.uniqueId).join()) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, previousStateUnsaved)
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
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, sectorCannotTakeYou)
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
        playerData.load(playerId = player.uniqueId, stored = state?.extensions.orEmpty())
        try {
            if (state != null) synchronizePlayerState(state)
        } catch (exception: RuntimeException) {
            logger.warning("Could not apply the stored state of ${player.uniqueId}: $exception")
            player.kick(playerStateLoadFailed)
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
        // Before the arrival actions, so a title a plugin shows there replaces this one.
        welcomeTitles?.show(player = player, arrival = response.arrival)
        arrivals.arrive(player = player, response = response)
    }

    // Saved even after a transfer: the backend takes the save only while this sector still owns the player.
    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent): Unit {
        val playerId = event.player.uniqueId
        val leftMidTransfer = transferringPlayers.forget(playerId)
        if (loadedPlayers.remove(playerId)) save(playerId = playerId, rejectionExpected = leftMidTransfer)
        remoteRespawnPoints.forget(playerId)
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

    // Ops with bypassesPlayerLimit may join a full server in vanilla; this refuses them too.
    private fun refusalOf(event: AsyncPlayerPreLoginEvent): LoginRefusal? {
        val profileBans = server.getBanList(BanListType.PROFILE)
        if (profileBans.isBanned(event.playerProfile)) {
            val reason = profileBans.getBanEntry(event.playerProfile)?.reason
            return LoginRefusal(
                result = AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                message = banMessage(
                    reason = reason,
                    banned = "multiplayer.disconnect.banned",
                    bannedWithReason = "multiplayer.disconnect.banned.reason",
                ),
            )
        }
        val ipBans = server.getBanList(BanListType.IP)
        if (ipBans.isBanned(event.address)) {
            val reason = ipBans.getBanEntry(event.address)?.reason
            return LoginRefusal(
                result = AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                message = banMessage(
                    reason = reason,
                    banned = "multiplayer.disconnect.ip_banned",
                    bannedWithReason = "multiplayer.disconnect.banned_ip.reason",
                ),
            )
        }
        if (server.hasWhitelist()) {
            val player = server.getOfflinePlayer(event.uniqueId)
            if (!player.isWhitelisted && !player.isOp) {
                return LoginRefusal(
                    result = AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST,
                    message = Component.translatable("multiplayer.disconnect.not_whitelisted"),
                )
            }
        }
        if (server.onlinePlayers.size >= server.maxPlayers) {
            return LoginRefusal(
                result = AsyncPlayerPreLoginEvent.Result.KICK_FULL,
                message = Component.translatable("multiplayer.disconnect.server_full"),
            )
        }
        return null
    }

    private fun banMessage(reason: String?, banned: String, bannedWithReason: String): Component =
        if (reason.isNullOrBlank()) {
            Component.translatable(banned)
        } else {
            Component.translatable(bannedWithReason, Component.text(reason))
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
