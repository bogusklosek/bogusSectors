package dev.klosek.sectors.paper.infra.config

import dev.klosek.paperink.core.annotation.Comment
import dev.klosek.paperink.core.annotation.Range
import dev.klosek.paperink.core.config.InkConfig
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.paper.domain.model.SectorRule
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// paperink reads a root config through a constructor that takes nothing and its var properties, so this is not a data class.
class PaperConfig : InkConfig() {
    var server: ServerSettings = ServerSettings()
    var sector: SectorSettings = SectorSettings()
    var welcome: WelcomeSettings = WelcomeSettings()
    var borderWarning: BorderWarningSettings = BorderWarningSettings()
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

    var sectorRules: Map<SectorRule, Boolean> = mapOf()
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

    @Comment("Placeholders: {sector}, {type}.")
    var title: String = "<#FAEDCB>{sector}",
    var subtitle: String = "<#B8B8C6>Miło Cię tutaj widzieć!",
)

data class BorderWarningSettings(
    var enabled: Boolean = true,

    @Comment("Distance to the crossing point, not the world border.")
    @Range(min = 0L, max = 25L)
    var distance: Double = 20.0,

    @Comment("BOSSBAR or ACTIONBAR.")
    var type: BorderWarningType = BorderWarningType.BOSSBAR,

    @Comment("Placeholders: {blocks}, {sector}.")
    var message: String = "<#FAEDCB>Przejście do <#F7D9C4>{sector} <#B8B8C6>· <white>{blocks} m",

    var bossbarColor: String = "WHITE",
    var bossbarOverlay: String = "PROGRESS",
)

enum class BorderWarningType { BOSSBAR, ACTIONBAR }