package dev.klosek.sectors.velocity.infra.config

import dev.klosek.paperink.core.annotation.Comment
import dev.klosek.paperink.core.config.InkConfig
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds


class ProxyConfig : InkConfig() {
    var server: ServerSettings = ServerSettings()
    @Comment("Every message below is MiniMessage.")
    var messages: MessageSettings = MessageSettings()
}

data class MessageSettings(
    @Comment("Shown when a sector kicks a player without a reason.")
    var disconnected: String = "You were disconnected from your sector.",
)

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
)

data class TlsPathSettings(
    var certificateChain: String = "tls/client.pem",
    var privateKey: String = "tls/client-key.pem",
    var trustedCertificates: String = "tls/ca.pem",
)
