package dev.klosek.sectors.velocity.infra.config

import dev.klosek.sectors.common.connection.BackendClientSettings
import dev.klosek.sectors.common.connection.TlsSettings
import dev.klosek.sectors.common.connection.TransportType
import io.netty.handler.ssl.SslProvider
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import java.nio.file.Path

private val SSL_PROVIDER = SslProvider.JDK
private val TRANSPORT = TransportType.AUTO
private const val HANDLER_THREADS = 1
private const val MILLISECONDS_PER_TICK = 50L

fun String.toComponent(): Component = MiniMessage.miniMessage().deserialize(this)

fun ServerSettings.toBackendClientSettings(dataFolder: Path): BackendClientSettings =
    BackendClientSettings(
        host = host,
        port = port,
        tls = TlsSettings(
            certificateChain = dataFolder.resolve(tls.certificateChain),
            privateKey = dataFolder.resolve(tls.privateKey),
            trustedCertificates = dataFolder.resolve(tls.trustedCertificates),
        ),
        sslProvider = SSL_PROVIDER,
        transport = TRANSPORT,
        connectTimeout = connectTimeout,
        handshakeTimeout = handshakeTimeout,
        requestTimeout = requestTimeout,
        pingInterval = pingInterval,
        readIdleTimeout = readIdleTimeout,
        reconnectMinDelay = reconnectMinDelay,
        reconnectMaxDelay = reconnectMaxDelay,
        handlerThreads = HANDLER_THREADS,
    )