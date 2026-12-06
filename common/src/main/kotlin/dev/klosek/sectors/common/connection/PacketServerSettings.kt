package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.MAX_FRAME_BYTES
import io.netty.handler.ssl.SslProvider
import kotlin.time.Duration

data class PacketServerSettings(
    val bindAddress: String,
    val port: Int,
    val tls: TlsSettings,
    val sslProvider: SslProvider,
    val transport: TransportType,
    val maxFrameBytes: Int = MAX_FRAME_BYTES,
    val handshakeTimeout: Duration,
    val registrationTimeout: Duration,
    val readIdleTimeout: Duration,
    val requestTimeout: Duration,
    val ioThreads: Int,
    val handlerThreads: Int,
    val handlerQueueCapacity: Int,
) {
    init {
        require(port in 0..65535) { "port must be in 0..65535, was $port" }
        require(maxFrameBytes >= 64) { "maxFrameBytes must be at least 64, was $maxFrameBytes" }
        require(handshakeTimeout.isPositive()) { "handshakeTimeout must be positive, was $handshakeTimeout" }
        require(registrationTimeout.isPositive()) { "registrationTimeout must be positive, was $registrationTimeout" }
        require(readIdleTimeout.isPositive()) { "readIdleTimeout must be positive, was $readIdleTimeout" }
        require(requestTimeout.isPositive()) { "requestTimeout must be positive, was $requestTimeout" }
        require(ioThreads >= 1) { "ioThreads must be at least 1, was $ioThreads" }
        require(handlerThreads >= 1) { "handlerThreads must be at least 1, was $handlerThreads" }
        require(handlerQueueCapacity >= 1) { "handlerQueueCapacity must be at least 1, was $handlerQueueCapacity" }
    }
}
