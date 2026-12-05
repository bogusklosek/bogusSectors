package dev.klosek.sectors.backend.infra.config

import dev.klosek.sectors.common.connection.PacketServerSettings
import dev.klosek.sectors.common.connection.TlsSettings
import dev.klosek.sectors.common.connection.TransportType
import io.netty.handler.ssl.SslProvider
import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration
import kotlin.time.toKotlinDuration

@ConfigurationProperties("sectors.server")
data class PacketServerProperties(
    val tls: TlsSettings,
    val bindAddress: String = "0.0.0.0",
    val port: Int = 25600,
    val sslProvider: SslProvider = SslProvider.OPENSSL,
    val transport: TransportType = TransportType.AUTO,
    val maxFrameBytes: Int = 8_388_608,
    val handshakeTimeout: Duration = Duration.ofSeconds(5),
    val registrationTimeout: Duration = Duration.ofSeconds(5),
    val readIdleTimeout: Duration = Duration.ofSeconds(5),
    val requestTimeout: Duration = Duration.ofSeconds(5),
    val ioThreads: Int = 4,
    val handlerThreads: Int = 4,
    val handlerQueueCapacity: Int = 65_536,
    val inactiveTimeout: Duration = Duration.ofSeconds(5),
    val evictionInterval: Duration = Duration.ofSeconds(1),
    val transferTimeout: Duration = Duration.ofSeconds(10),
    val transferCooldown: Duration = Duration.ofSeconds(15),
) {
    fun toSettings(): PacketServerSettings =
        PacketServerSettings(
            bindAddress = bindAddress,
            port = port,
            tls = tls,
            sslProvider = sslProvider,
            transport = transport,
            maxFrameBytes = maxFrameBytes,
            handshakeTimeout = handshakeTimeout.toKotlinDuration(),
            registrationTimeout = registrationTimeout.toKotlinDuration(),
            readIdleTimeout = readIdleTimeout.toKotlinDuration(),
            requestTimeout = requestTimeout.toKotlinDuration(),
            ioThreads = ioThreads,
            handlerThreads = handlerThreads,
            handlerQueueCapacity = handlerQueueCapacity,
        )
}
