package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.MAX_FRAME_BYTES
import io.netty.handler.ssl.SslProvider
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

data class BackendClientSettings(
    val host: String,
    val port: Int,
    val tls: TlsSettings,
    val sslProvider: SslProvider,
    val transport: TransportType,
    val maxFrameBytes: Int = MAX_FRAME_BYTES,
    val connectTimeout: Duration,
    val handshakeTimeout: Duration,
    val requestTimeout: Duration,
    val pingInterval: Duration,
    val readIdleTimeout: Duration,
    val reconnectMinDelay: Duration,
    val reconnectMaxDelay: Duration,
    val handlerThreads: Int,
) {
    init {
        require(host.isNotBlank()) { "host must not be blank" }
        require(port in 1..65535) { "port must be in 1..65535, was $port" }
        require(maxFrameBytes >= 64) { "maxFrameBytes must be at least 64, was $maxFrameBytes" }
        require(connectTimeout.isPositive()) { "connectTimeout must be positive, was $connectTimeout" }
        require(handshakeTimeout.isPositive()) { "handshakeTimeout must be positive, was $handshakeTimeout" }
        require(requestTimeout.isPositive()) { "requestTimeout must be positive, was $requestTimeout" }
        require(pingInterval.isPositive()) { "pingInterval must be positive, was $pingInterval" }
        require(readIdleTimeout.isPositive()) { "readIdleTimeout must be positive, was $readIdleTimeout" }
        require(reconnectMinDelay >= 1.milliseconds) { "reconnectMinDelay must be at least 1 ms, was $reconnectMinDelay" }
        require(reconnectMaxDelay.isPositive()) { "reconnectMaxDelay must be positive, was $reconnectMaxDelay" }
        require(reconnectMinDelay <= reconnectMaxDelay) {
            "reconnectMinDelay must not exceed reconnectMaxDelay, was $reconnectMinDelay and $reconnectMaxDelay"
        }
        require(pingInterval < readIdleTimeout) {
            "pingInterval must be shorter than readIdleTimeout, was $pingInterval and $readIdleTimeout"
        }
        require(handlerThreads >= 1) { "handlerThreads must be at least 1, was $handlerThreads" }
    }
}
