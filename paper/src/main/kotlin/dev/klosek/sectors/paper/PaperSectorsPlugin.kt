package dev.klosek.sectors.paper

import dev.klosek.paperink.core.config.ConfigManager
import dev.klosek.sectors.api.Sectors
import dev.klosek.sectors.common.SectorsProtocol
import dev.klosek.sectors.common.sector.ChannelMessageDelivery
import dev.klosek.sectors.common.sector.ChatMessage
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.paper.application.service.ActiveSectors
import dev.klosek.sectors.paper.application.service.PlayerDataStore
import dev.klosek.sectors.paper.application.service.PlayerStateSaves
import dev.klosek.sectors.paper.application.service.SectorAnomalyDetector
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import dev.klosek.sectors.paper.application.usecase.CapturePlayerStateUseCase
import dev.klosek.sectors.paper.application.usecase.SynchronizePlayerStateUseCase
import dev.klosek.sectors.paper.application.usecase.TransferPlayerUseCase
import dev.klosek.sectors.paper.domain.model.BorderSquare
import dev.klosek.sectors.paper.domain.model.BorderTriggerZone
import dev.klosek.sectors.paper.domain.model.SectorBorders
import dev.klosek.sectors.paper.domain.model.SectorRule
import dev.klosek.sectors.paper.domain.repository.SectorDirectoryGateway
import dev.klosek.sectors.paper.infra.backend.adapter.BackendChatAdapter
import dev.klosek.sectors.paper.infra.backend.adapter.BackendPlayerStateAdapter
import dev.klosek.sectors.paper.infra.backend.adapter.BackendSectorDirectoryAdapter
import dev.klosek.sectors.paper.infra.backend.adapter.BackendTransferAdapter
import dev.klosek.sectors.paper.infra.config.BorderWarningSettings
import dev.klosek.sectors.paper.infra.config.PaperConfig
import dev.klosek.sectors.paper.infra.config.autosaveSlots
import dev.klosek.sectors.paper.infra.config.checkPeriodTicks
import dev.klosek.sectors.paper.infra.config.heartbeatPeriodTicks
import dev.klosek.sectors.paper.infra.config.toBackendClientSettings
import dev.klosek.sectors.paper.infra.config.toComponent
import dev.klosek.sectors.paper.infra.config.toRegisterRequest
import dev.klosek.sectors.paper.infra.config.toWelcomeTitles
import dev.klosek.sectors.paper.infra.integration.SectorPlaceholderExpansion
import dev.klosek.sectors.paper.infra.paper.adapter.PaperPlayerStateAdapter
import dev.klosek.sectors.paper.infra.paper.api.ChannelReceivers
import dev.klosek.sectors.paper.infra.paper.api.PaperArrivals
import dev.klosek.sectors.paper.infra.paper.api.PaperSectorsApi
import dev.klosek.sectors.paper.infra.paper.adapter.PaperDepartureAdapter
import dev.klosek.sectors.paper.infra.paper.adapter.PaperTransferEntityAdapter
import dev.klosek.sectors.paper.infra.paper.adapter.PortalArrivals
import dev.klosek.sectors.paper.infra.paper.adapter.RemoteRespawnPoints
import dev.klosek.sectors.paper.infra.paper.command.CommandRegistrar
import dev.klosek.sectors.paper.infra.paper.command.SectorStatsCommand
import dev.klosek.sectors.paper.infra.paper.gui.SectorStatsGui
import dev.klosek.sectors.paper.infra.paper.listener.AdvancementAnnouncementListener
import dev.klosek.sectors.paper.infra.paper.listener.BorderWarningListener
import dev.klosek.sectors.paper.infra.paper.listener.ChatSyncListener
import dev.klosek.sectors.paper.infra.paper.listener.PlayerBorderListener
import dev.klosek.sectors.paper.infra.paper.listener.PlayerMoveListener
import dev.klosek.sectors.paper.infra.paper.listener.PlayerRespawnListener
import dev.klosek.sectors.paper.infra.paper.listener.PlayerSessionListener
import dev.klosek.sectors.paper.infra.paper.listener.PortalListener
import dev.klosek.sectors.paper.infra.paper.listener.SectorRulesListener
import dev.klosek.sectors.paper.infra.paper.listener.SilentDeaths
import dev.klosek.sectors.paper.infra.paper.listener.TransferLockListener
import dev.klosek.sectors.paper.infra.paper.listener.TransferStarter
import dev.klosek.sectors.paper.infra.paper.scheduler.PlayerAutosaveTask
import dev.klosek.sectors.paper.infra.paper.scheduler.SectorAlertTask
import dev.klosek.sectors.paper.infra.paper.scheduler.SectorHeartbeatTask
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import org.bukkit.GameRule
import org.bukkit.GameRules
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

private const val SHUTDOWN_SAVE_TIMEOUT_SECONDS = 5L
private const val SECTOR_REFRESH_TICKS = 100L
private const val ACTION_BAR_RESEND_TICKS = 40L
private const val STATE_SAVE_RETRY_TICKS = 100L
private const val AUTOSAVE_SLOT_TICKS = 20L

private val SECTOR_GAME_RULES: Map<SectorRule, GameRule<Boolean>> = mapOf(
    SectorRule.PVP to GameRules.PVP,
    SectorRule.MOB_SPAWNING to GameRules.SPAWN_MOBS,
    SectorRule.FALL_DAMAGE to GameRules.FALL_DAMAGE,
    SectorRule.FIRE_DAMAGE to GameRules.FIRE_DAMAGE,
    SectorRule.WEATHER_CYCLE to GameRules.ADVANCE_WEATHER,
    SectorRule.DAYLIGHT_CYCLE to GameRules.ADVANCE_TIME,
)

class PaperSectorsPlugin : JavaPlugin() {

    private var client: BackendClient? = null
    private var sessionListener: PlayerSessionListener? = null
    private var playerStateSaves: PlayerStateSaves? = null

    override fun onEnable() {
        val config = ConfigManager(dataFolder).register<PaperConfig>("config.yml")
        val world = server.getWorld(config.sector.world)
            ?: error("sector world '${config.sector.world}' is not loaded")
        val registration = config.sector.toRegisterRequest(world.environment)
        val borders = SectorBorders(registration.bounds)
        world.applySectorBorder(borders.worldBorder)
        world.applySectorGameRules(config.sector.sectorRules)

        val packets = PacketTypes(SectorsProtocol.packetTypes)
        val channelReceivers = ChannelReceivers(serverThread = server.scheduler.getMainThreadExecutor(this), logger = logger)
        val backendClient = BackendClient(
            settings = config.server.toBackendClientSettings(dataFolder.toPath()),
            packets = packets,
            handlers = PacketHandlers.Builder(packets)
                .onMessage(ChannelMessageDelivery::class) { message, _ -> channelReceivers.deliver(message) }
                .onMessage(ChatMessage::class) { message, _ ->
                    val component = GsonComponentSerializer.gson().deserialize(message.component)
                    server.scheduler.getMainThreadExecutor(this).execute { server.sendMessage(component) }
                }
                .build(),
            registration = registration,
        )
        client = backendClient
        backendClient.start()

        val spawn = config.sector.spawn
        val sectorSpawn = Location(world, spawn.x, spawn.y, spawn.z, spawn.yaw, spawn.pitch)
        val remoteRespawnPoints = RemoteRespawnPoints()
        val playerData = PlayerDataStore()
        val silentDeaths = SilentDeaths()
        server.pluginManager.registerEvents(silentDeaths, this)
        val arrivals = PaperArrivals(logger)
        val advancementAnnouncements = AdvancementAnnouncementListener()
        server.pluginManager.registerEvents(advancementAnnouncements, this)
        val playerStates = PaperPlayerStateAdapter(
            plugin = this,
            sectorId = config.sector.id,
            world = world,
            worldType = registration.world,
            bounds = registration.bounds,
            remoteRespawnPoints = remoteRespawnPoints,
            playerData = playerData,
            advancementAnnouncements = advancementAnnouncements,
            silentDeaths = silentDeaths,
        )
        val transferEntities = PaperTransferEntityAdapter(server)
        val transferringPlayers = TransferringPlayers()
        val stateSaves = PlayerStateSaves(BackendPlayerStateAdapter(backendClient))
        playerStateSaves = stateSaves
        val portalArrivals = PortalArrivals(
            world = world,
            worldType = registration.world,
            bounds = registration.bounds,
            borderTriggerDistance = registration.borderTriggerDistance,
            serverThread = server.scheduler.getMainThreadExecutor(this),
        )
        val welcomeTitles = if (config.welcome.enabled) {
            config.welcome.toWelcomeTitles(sector = config.sector, messages = config.messages)
        } else {
            null
        }
        val listener = PlayerSessionListener(
            server = server,
            world = world,
            worldType = registration.world,
            sectorSpawn = sectorSpawn,
            portalArrivals = portalArrivals,
            capturePlayerState = CapturePlayerStateUseCase(playerStates),
            synchronizePlayerState = SynchronizePlayerStateUseCase(playerStates),
            playerStateSaves = stateSaves,
            transferringPlayers = transferringPlayers,
            transferEntities = transferEntities,
            playerData = playerData,
            remoteRespawnPoints = remoteRespawnPoints,
            arrivals = arrivals,
            welcomeTitles = welcomeTitles,
            client = backendClient,
            messages = config.messages,
            logger = logger,
        )
        sessionListener = listener
        server.pluginManager.registerEvents(listener, this)
        val triggerZone = BorderTriggerZone(bounds = registration.bounds, distance = registration.borderTriggerDistance)
        val sectorDirectory = BackendSectorDirectoryAdapter(backendClient)
        val activeSectors = ActiveSectors(directory = sectorDirectory, world = registration.world)
        server.scheduler.runTaskTimer(this, Runnable { activeSectors.refresh() }, 0L, SECTOR_REFRESH_TICKS)
        val borderWarnings = if (config.borderWarning.enabled) {
            startBorderWarnings(settings = config.borderWarning, triggerZone = triggerZone, activeSectors = activeSectors)
        } else {
            null
        }
        val transfers = TransferStarter(
            transferPlayer = TransferPlayerUseCase(
                playerStates = playerStates,
                playerStateSaves = stateSaves,
                transfers = BackendTransferAdapter(backendClient),
                transferEntities = transferEntities,
                transferringPlayers = transferringPlayers,
                departures = PaperDepartureAdapter(server),
                serverThread = server.scheduler.getMainThreadExecutor(this),
            ),
            messages = config.messages,
            logger = logger,
        )
        val playerBorders = PlayerBorderListener(plugin = this, world = world, borders = borders)
        server.pluginManager.registerEvents(playerBorders, this)
        server.pluginManager.registerEvents(
            PlayerMoveListener(
                world = world,
                bounds = registration.bounds,
                borderTriggerZone = triggerZone,
                activeSectors = activeSectors,
                transfers = transfers,
                transferringPlayers = transferringPlayers,
                borderWarnings = borderWarnings,
                playerBorders = playerBorders,
                messages = config.messages,
            ),
            this,
        )
        server.pluginManager.registerEvents(
            PlayerRespawnListener(
                world = world,
                worldType = registration.world,
                sectorSpawn = sectorSpawn,
                remoteRespawnPoints = remoteRespawnPoints,
                transfers = transfers,
            ),
            this,
        )
        server.pluginManager.registerEvents(
            PortalListener(
                world = world,
                transfers = transfers,
                transferringPlayers = transferringPlayers,
            ),
            this,
        )
        server.pluginManager.registerEvents(TransferLockListener(transferringPlayers), this)
        server.pluginManager.registerEvents(ChatSyncListener(chat = BackendChatAdapter(backendClient), console = server.consoleSender), this)
        server.pluginManager.registerEvents(SectorRulesListener(config.sector.sectorRules.filterValues { it }.keys), this)

        server.scheduler.runTaskTimer(
            this,
            SectorHeartbeatTask(server, backendClient),
            0L,
            config.server.heartbeatPeriodTicks(),
        )
        server.scheduler.runTaskTimer(this, Runnable { stateSaves.retryUnanswered() }, STATE_SAVE_RETRY_TICKS, STATE_SAVE_RETRY_TICKS)
        server.scheduler.runTaskTimer(
            this,
            PlayerAutosaveTask(sessionListener = listener, slots = config.server.autosaveSlots()),
            AUTOSAVE_SLOT_TICKS,
            AUTOSAVE_SLOT_TICKS,
        )
        registerCommands(config = config, sectorDirectory = sectorDirectory)
        server.servicesManager.register(
            Sectors::class.java,
            PaperSectorsApi(
                server = server,
                world = world,
                registration = registration,
                activeSectors = activeSectors,
                transfers = transfers,
                playerData = playerData,
                transferringPlayers = transferringPlayers,
                arrivals = arrivals,
                channelReceivers = channelReceivers,
                client = backendClient,
                serverThread = server.scheduler.getMainThreadExecutor(this),
            ),
            this,
            ServicePriority.Normal,
        )
        if (config.sectorAlerts.enabled) startSectorAlerts(config = config, sectorDirectory = sectorDirectory)
        if (server.pluginManager.isPluginEnabled("PlaceholderAPI")) {
            SectorPlaceholderExpansion(sectorName = registration.name, pluginVersion = pluginMeta.version).register()
        }
    }

    private fun registerCommands(config: PaperConfig, sectorDirectory: SectorDirectoryGateway): Unit {
        val commands = CommandRegistrar(
            commandMap = server.commandMap,
            namespace = name.lowercase(),
            noPermissionMessage = config.messages.noPermission.toComponent(),
        )
        commands.register(
            SectorStatsCommand(
                directory = sectorDirectory,
                statsGui = SectorStatsGui(settings = config.statsGui, messages = config.messages),
                messages = config.messages,
                serverThread = server.scheduler.getMainThreadExecutor(this),
            ),
        )
    }

    private fun startSectorAlerts(config: PaperConfig, sectorDirectory: SectorDirectoryGateway): Unit {
        val settings = config.sectorAlerts
        val task = SectorAlertTask(
            directory = sectorDirectory,
            detector = SectorAnomalyDetector(settings.msptThreshold),
            settings = settings,
            messages = config.messages,
            server = server,
            serverThread = server.scheduler.getMainThreadExecutor(this),
        )
        server.scheduler.runTaskTimer(this, task, settings.checkPeriodTicks(), settings.checkPeriodTicks())
    }

    private fun startBorderWarnings(
        settings: BorderWarningSettings,
        triggerZone: BorderTriggerZone,
        activeSectors: ActiveSectors,
    ): BorderWarningListener {
        val listener = BorderWarningListener(triggerZone = triggerZone, activeSectors = activeSectors, settings = settings)
        server.pluginManager.registerEvents(listener, this)
        server.scheduler.runTaskTimer(this, Runnable { listener.resendActionBars() }, ACTION_BAR_RESEND_TICKS, ACTION_BAR_RESEND_TICKS)
        return listener
    }

    override fun onDisable() {
        // Paper disables plugins before it kicks players, so no PlayerQuitEvent reaches this plugin at shutdown.
        try {
            sessionListener?.saveAll()?.get(SHUTDOWN_SAVE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (exception: TimeoutException) {
            logger.warning("Saving player states timed out during shutdown")
        }
        val unsaved = playerStateSaves?.unansweredCount() ?: 0
        if (unsaved > 0) logger.severe("$unsaved player states never reached the backend and are lost")
        client?.close()
    }
}

private fun World.applySectorBorder(border: BorderSquare): Unit {
    worldBorder.setCenter(border.centerX, border.centerZ)
    worldBorder.size = border.size
}

private fun World.applySectorGameRules(rules: Map<SectorRule, Boolean>): Unit {
    for ((rule, gameRule) in SECTOR_GAME_RULES) {
        val cancelled = rules[rule] ?: continue
        setGameRule(gameRule, !cancelled)
    }
}
