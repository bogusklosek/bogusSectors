package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.GoAwayReason
import kotlinx.serialization.KSerializer
import kotlinx.serialization.protobuf.ProtoBuf
import java.util.concurrent.CompletableFuture

internal const val LENGTH_PREFIX_BYTES: Int = 4

private const val KIND_BYTES = 1
private const val REQUEST_HEADER_BYTES = 8
private const val REGISTER_HEADER_BYTES = 10
private const val RESPONSE_HEADER_BYTES = 4
private const val ERROR_HEADER_BYTES = 5
private const val ERROR_MESSAGE_MAX_BYTES = 256
private const val MESSAGE_HEADER_BYTES = 4
private const val GOAWAY_BYTES = 1

// frameBytes is an upper bound of the encoded frame, length prefix included; the queue adds and subtracts exactly this number.
internal sealed class OutboundFrame(val frameBytes: Int) {
    internal fun fits(maxFrameBytes: Int): Boolean = frameBytes <= maxFrameBytes + LENGTH_PREFIX_BYTES

    // Also the pending-map entry; requestId and deadlineTick are written on the event loop only.
    class Request<R : Any>(
        val typeId: Int,
        private val responseSerializer: KSerializer<R>,
        val payload: ByteArray,
        private val future: CompletableFuture<R>,
        val isRegister: Boolean,
    ) : OutboundFrame(
        LENGTH_PREFIX_BYTES + KIND_BYTES + (if (isRegister) REGISTER_HEADER_BYTES else REQUEST_HEADER_BYTES) + payload.size,
    ) {
        var requestId: Int = 0
        var deadlineTick: Long = 0L

        fun complete(response: ByteArray) {
            val value = try {
                ProtoBuf.decodeFromByteArray(responseSerializer, response)
            } catch (failure: Exception) {
                future.completeExceptionally(failure)
                return
            }
            future.complete(value)
        }

        fun fail(cause: Throwable) {
            future.completeExceptionally(cause)
        }
    }

    class Response(
        val requestId: Int,
        val payload: ByteArray,
        // Null for an ordinary request; RegistrationResponse.accepted for a REGISTER answer.
        val registration: Boolean?,
    ) : OutboundFrame(LENGTH_PREFIX_BYTES + KIND_BYTES + RESPONSE_HEADER_BYTES + payload.size)

    class Error(
        val requestId: Int,
        val code: ErrorCode,
        val message: String,
        val closesConnection: Boolean,
    ) : OutboundFrame(LENGTH_PREFIX_BYTES + KIND_BYTES + ERROR_HEADER_BYTES + ERROR_MESSAGE_MAX_BYTES)

    class Message(val typeId: Int, val payload: ByteArray) :
        OutboundFrame(LENGTH_PREFIX_BYTES + KIND_BYTES + MESSAGE_HEADER_BYTES + payload.size)

    data object Ping : OutboundFrame(LENGTH_PREFIX_BYTES + KIND_BYTES)

    data object Pong : OutboundFrame(LENGTH_PREFIX_BYTES + KIND_BYTES)

    class GoAway private constructor(val reason: GoAwayReason) :
        OutboundFrame(LENGTH_PREFIX_BYTES + KIND_BYTES + GOAWAY_BYTES) {
        companion object {
            private val instances: List<GoAway> = GoAwayReason.entries.map { GoAway(it) }

            fun of(reason: GoAwayReason): GoAway = instances[reason.ordinal]
        }
    }
}
