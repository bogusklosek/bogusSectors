package dev.klosek.sectors.common.connection

import io.netty.channel.WriteBufferWaterMark
import kotlin.time.Duration

internal const val HIGH_WATERMARK_BYTES: Int = 256 * 1024

internal val WRITE_BUFFER_WATER_MARK: WriteBufferWaterMark = WriteBufferWaterMark(32 * 1024, HIGH_WATERMARK_BYTES)

internal enum class ConnectionSide { SERVER, CLIENT }

internal data class ConnectionSettings(
    val side: ConnectionSide,
    val maxFrameBytes: Int,
    val requestTimeout: Duration,
    val readIdleTimeout: Duration,
    val pingInterval: Duration,
    val registrationTimeout: Duration,
) {
    init {
        require(maxFrameBytes >= 64) { "maxFrameBytes must be at least 64, was $maxFrameBytes" }
        require(requestTimeout.isPositive()) { "requestTimeout must be positive, was $requestTimeout" }
        require(readIdleTimeout.isPositive()) { "readIdleTimeout must be positive, was $readIdleTimeout" }
        require(pingInterval.isPositive()) { "pingInterval must be positive, was $pingInterval" }
        require(registrationTimeout.isPositive()) { "registrationTimeout must be positive, was $registrationTimeout" }
    }
}
