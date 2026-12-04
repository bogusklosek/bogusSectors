package dev.klosek.sectors.velocity.infra.config

import dev.klosek.sectors.common.connection.BackendClientSettings
import dev.klosek.sectors.common.connection.TlsSettings
import dev.klosek.sectors.common.connection.TransportType
import io.netty.handler.ssl.SslProvider
import java.nio.file.Path

private val SSL_PROVIDER = SslProvider.JDK
private val TRANSPORT = TransportType.AUTO
private const val MAX_FRAME_BYTES = 1024 * 1024
private const val HANDLER_THREADS = 1
private const val MILLISECONDS_PER_TICK = 50L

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
        maxFrameBytes = MAX_FRAME_BYTES,
        connectTimeout = connectTimeout,
        handshakeTimeout = handshakeTimeout,
        requestTimeout = requestTimeout,
        pingInterval = pingInterval,
        readIdleTimeout = readIdleTimeout,
        reconnectMinDelay = reconnectMinDelay,
        reconnectMaxDelay = reconnectMaxDelay,
        handlerThreads = HANDLER_THREADS,
    )