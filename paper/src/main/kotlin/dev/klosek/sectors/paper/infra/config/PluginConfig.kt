package dev.klosek.sectors.paper.infra.config

import dev.klosek.paperink.core.annotation.Comment
import dev.klosek.paperink.core.annotation.Range
import dev.klosek.paperink.core.config.InkConfig
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.paper.domain.model.SectorRule
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PaperConfig : InkConfig() {
    var server: ServerSettings = ServerSettings()
    var sector: SectorSettings = SectorSettings()
    var welcome: WelcomeSettings = WelcomeSettings()
    var borderWarning: BorderWarningSettings = BorderWarningSettings()
    @Comment("Every message and item text below is MiniMessage.")
    var messages: MessageSettings = MessageSettings()
    var statsGui: StatsGuiSettings = StatsGuiSettings()
    var sectorAlerts: SectorAlertSettings = SectorAlertSettings()
}

data class ServerSettings(
    var host: String = "127.0.0.1",
    var port: Int = 25600,

    @Comment("PEM files. Relative paths resolve against the plugin folder.")
    var tls: TlsPathSettings = TlsPathSettings(),

    var requestTimeout: Duration = 5.seconds,
    var connectTimeout: Duration = 5.seconds,
    var handshakeTimeout: Duration = 5.seconds,

    var pingInterval: Duration = 1.seconds,

    @Comment("Sector heartbeat period, rounded down to whole server ticks (50 ms).")
    var heartbeatInterval: Duration = 1.seconds,

    @Comment("The connection closes after this long without inbound bytes. Must exceed pingInterval.")
    var readIdleTimeout: Duration = 5.seconds,

    @Comment("Reconnect delay doubles after each failed attempt, up to reconnectMaxDelay.")
    var reconnectMinDelay: Duration = 100.milliseconds,
    var reconnectMaxDelay: Duration = 2.seconds,

    @Comment("Every online player's state is saved once per interval, spread evenly over it in whole seconds.")
    var autosaveInterval: Duration = 5.minutes,
)

data class TlsPathSettings(
    var certificateChain: String = "tls/client.pem",
    var privateKey: String = "tls/client-key.pem",
    var trustedCertificates: String = "tls/ca.pem",
)

data class SectorSettings(
    @Comment("Must match the server name registered on the proxy.")
    var id: String = "spawn-1",
    var name: String = "spawn-1",

    @Comment("New players are directed to a SPAWN sector.")
    var type: SectorType = SectorType.SPAWN,

    var world: String = "world",

    var borderTriggerDistance: Double = 7.0,
    var spawn: SpawnSettings = SpawnSettings(),
    var maxPlayers: Int = 50,

    var minX: Int = -75,
    var maxX: Int = 75,
    var minZ: Int = -75,
    var maxZ: Int = 75,

    @Comment("true stops it in this sector, e.g. BLOCK_BREAK: true. PVP, MOB_SPAWNING, FALL_DAMAGE, FIRE_DAMAGE, WEATHER_CYCLE and DAYLIGHT_CYCLE set the world's gamerule on startup; a rule left out does not touch it. Damage and item rules cover players.")
    var sectorRules: Map<SectorRule, Boolean> = SectorRule.entries.associateWith { false },
)

data class SpawnSettings(
    var x: Double = 0.0,
    var y: Double = 64.0,
    var z: Double = 0.0,
    var yaw: Float = 0f,
    var pitch: Float = 0f
)

data class WelcomeSettings(
    var enabled: Boolean = true,

    @Comment("Shown on joining the server. Placeholders: {sector}, {type}.")
    var join: TitleSettings = TitleSettings(title = "<#FAEDCB>Welcome!", subtitle = "<#B8B8C6>You are in sector <#F7D9C4>{sector}"),

    @Comment("Shown on arriving from another sector. Placeholders: {sector}, {type}.")
    var transfer: TitleSettings = TitleSettings(title = "<#FAEDCB>Welcome!", subtitle = "<#B8B8C6>You crossed into sector <#F7D9C4>{sector}"),
)

data class TitleSettings(
    var title: String = "",
    var subtitle: String = "",
)

data class BorderWarningSettings(
    var enabled: Boolean = true,

    @Comment("Distance to the crossing point, not the world border.")
    @Range(min = 0L, max = 50L)
    var distance: Double = 30.0,

    @Comment("BOSSBAR or ACTIONBAR.")
    var type: BorderWarningType = BorderWarningType.BOSSBAR,

    @Comment("Placeholders: {blocks}, {sector}.")
    var message: String = "<#FAEDCB>Crossing into <#F7D9C4>{sector} <#B8B8C6>· <white>{blocks} m",

    var bossbarColor: String = "WHITE",
    var bossbarOverlay: String = "PROGRESS",
)

enum class BorderWarningType { BOSSBAR, ACTIONBAR }

data class MessageSettings(
    var noPermission: String = "<#F4A6A6>You do not have permission to use this command.",
    var playersOnly: String = "<#F4A6A6>Only players can use this command.",
    var sectorsUnavailable: String = "<#F4A6A6>Could not load the sector list. Try again in a moment.",

    var transferUnavailable: String = "You cannot cross this border right now. Try again in a moment.",
    var nextSectorFull: String = "The next sector is full. Try again in a moment.",
    var noSectorBeyond: String = "There is no sector beyond this border.",
    var noSectorThere: String = "There is no sector where this leads.",

    @Comment("Shown as the kick message when the transfer outcome is unknown.")
    var transferFailed: String = "Your transfer to the next sector failed. Please rejoin.",

    @Comment("Shown as the kick or login refusal message.")
    var playerStateLoadFailed: String = "Your player data could not be loaded. Try again in a moment.",
    var previousStateUnsaved: String = "Your data from your last visit is still being saved. Try again in a moment.",
    var sectorCannotTakeYou: String = "This sector cannot take you right now. Try again in a moment.",

    var transferCooldownTitle: String = "<red>Transfer cooldown",

    @Comment("Placeholders: {seconds}.")
    var transferCooldownSubtitle: String = "<red>{seconds}s left",

    @Comment("Shown as {status}, {type} and {world} in the stats GUI and the sector alerts.")
    var statuses: Map<SectorStatus, String> = mapOf(
        SectorStatus.ONLINE to "<#A8E6A1>Online",
        SectorStatus.FULL to "<#F4A6A6>Full",
    ),
    var sectorTypes: Map<SectorType, String> = mapOf(
        SectorType.SPAWN to "Spawn",
        SectorType.WORLD to "World",
    ),
    var worlds: Map<WorldType, String> = mapOf(
        WorldType.OVERWORLD to "Overworld",
        WorldType.NETHER to "Nether",
        WorldType.THE_END to "End",
    ),
)

data class StatsGuiSettings(
    var title: String = "<#FAEDCB>Sector stats",

    @Comment("Sectors fill every row but the last, which holds the page buttons and the summary.")
    @Range(min = 2L, max = 6L)
    var rows: Int = 6,

    @Comment("A sector's item shows its load: healthy below warningMspt, critical from criticalMspt up. One tick is 50 ms.")
    var warningMspt: Double = 30.0,
    var criticalMspt: Double = 45.0,
    var healthyMaterial: String = "LIME_CONCRETE",
    var warningMaterial: String = "YELLOW_CONCRETE",
    var criticalMaterial: String = "RED_CONCRETE",

    @Comment("Placeholders: {name}, {id}, {type}, {world}, {status}, {players}, {max_players}, {mspt}, {load} (percent of the tick).")
    var sectorName: String = "<#FAEDCB>{name}",
    var sectorLore: List<String> = listOf(
        "<#B8B8C6>ID: <white>{id}",
        "<#B8B8C6>Type: <white>{type} <#B8B8C6>· <white>{world}",
        "<#B8B8C6>Status: {status}",
        "",
        "<#B8B8C6>Players: <white>{players}<#B8B8C6>/<white>{max_players}",
        "<#B8B8C6>MSPT: <white>{mspt} ms <#B8B8C6>({load}%)",
    ),

    @Comment("Placeholders: {sectors}, {players}, {max_players}, {mspt} (average).")
    var summary: ItemSettings = ItemSettings(
        material = "NETHER_STAR",
        name = "<#FAEDCB>All sectors",
        lore = listOf(
            "<#B8B8C6>Sectors: <white>{sectors}",
            "<#B8B8C6>Players: <white>{players}<#B8B8C6>/<white>{max_players}",
            "<#B8B8C6>Average MSPT: <white>{mspt} ms",
        ),
    ),
    var previousPage: ItemSettings = ItemSettings(material = "ARROW", name = "<#FAEDCB>« Previous page"),
    var nextPage: ItemSettings = ItemSettings(material = "ARROW", name = "<#FAEDCB>Next page »"),

    @Comment("Fills the free slots of the last row.")
    var filler: String = "GRAY_STAINED_GLASS_PANE",
)

data class ItemSettings(
    var material: String = "STONE",
    var name: String = "",
    var lore: List<String> = listOf(),
)

data class SectorAlertSettings(
    @Comment("Tells players with the sectors.alerts permission when a sector lags, fills up or goes offline.")
    var enabled: Boolean = true,
    var checkInterval: Duration = 10.seconds,
    var msptThreshold: Double = 45.0,

    @Comment("Placeholders: those of statsGui.sectorName. An offline sector shows its last known stats.")
    var highMspt: String = "<#F4A6A6>⚠ <#FAEDCB>Sector <#F7D9C4>{name} <#FAEDCB>has high MSPT: <#F4A6A6>{mspt} ms <#B8B8C6>({load}%)",
    var full: String = "<#F4A6A6>⚠ <#FAEDCB>Sector <#F7D9C4>{name} <#FAEDCB>is full: <#F4A6A6>{players}/{max_players}",
    var offline: String = "<#F4A6A6>⚠ <#FAEDCB>Sector <#F7D9C4>{name} <#FAEDCB>stopped responding.",
)
