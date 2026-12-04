package dev.klosek.sectors.common.protocol

import io.netty.buffer.ByteBuf
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.codec.ByteToMessageDecoder
import io.netty.handler.codec.CorruptedFrameException

/**
 * Parses frames in place in the cumulation and passes them to [visitor]; nothing is added to the output.
 * After the first violation every further byte is discarded.
 */
class FrameDecoder(
    private val maxFrameBytes: Int,
    private val visitor: FrameVisitor,
) : ByteToMessageDecoder() {
    private var corrupted = false

    init {
        require(maxFrameBytes >= 1) { "maxFrameBytes must be at least 1, was $maxFrameBytes" }
    }

    override fun decode(ctx: ChannelHandlerContext, input: ByteBuf, out: MutableList<Any>) {
        readFrames(input)
    }

    private fun readFrames(input: ByteBuf) {
        if (corrupted) {
            input.skipBytes(input.readableBytes())
            return
        }
        while (input.readableBytes() >= LENGTH_BYTES) {
            val length = input.getInt(input.readerIndex())
            if (length < 1 || length > maxFrameBytes) {
                violation(input, "frame length $length is outside 1..$maxFrameBytes")
            }
            if (input.readableBytes() - LENGTH_BYTES < length) return
            dispatch(input, length)
            input.skipBytes(LENGTH_BYTES + length)
        }
    }

    private fun dispatch(input: ByteBuf, length: Int) {
        val kindIndex = input.readerIndex() + LENGTH_BYTES
        val kind = input.getByte(kindIndex).toInt()
        val start = kindIndex + KIND_BYTES
        val afterKind = length - KIND_BYTES
        when (kind) {
            FrameKind.REGISTER.code -> readRegister(input = input, start = start, afterKind = afterKind)
            FrameKind.REQUEST.code -> readRequest(input = input, start = start, afterKind = afterKind)
            FrameKind.RESPONSE.code -> readResponse(input = input, start = start, afterKind = afterKind)
            FrameKind.ERROR.code -> readError(input = input, start = start, afterKind = afterKind)
            FrameKind.MESSAGE.code -> readMessage(input = input, start = start, afterKind = afterKind)
            FrameKind.PING.code -> {
                if (afterKind != 0) violation(input, "PING frame length must be 1")
                visitor.onPing()
            }
            FrameKind.PONG.code -> {
                if (afterKind != 0) violation(input, "PONG frame length must be 1")
                visitor.onPong()
            }
            FrameKind.GOAWAY.code -> readGoAway(input = input, start = start, afterKind = afterKind)
            else -> violation(input, "unknown frame kind $kind")
        }
    }

    private fun readRegister(input: ByteBuf, start: Int, afterKind: Int) {
        if (afterKind < REGISTER_HEADER_BYTES) violation(input, "REGISTER frame is shorter than its header")
        visitor.onRegister(
            version = input.getUnsignedShort(start),
            requestId = input.getInt(start + SHORT_BYTES),
            typeId = input.getInt(start + SHORT_BYTES + INT_BYTES),
            frame = input,
            payloadIndex = start + REGISTER_HEADER_BYTES,
            payloadLength = afterKind - REGISTER_HEADER_BYTES,
        )
    }

    private fun readRequest(input: ByteBuf, start: Int, afterKind: Int) {
        if (afterKind < REQUEST_HEADER_BYTES) violation(input, "REQUEST frame is shorter than its header")
        visitor.onRequest(
            requestId = input.getInt(start),
            typeId = input.getInt(start + INT_BYTES),
            frame = input,
            payloadIndex = start + REQUEST_HEADER_BYTES,
            payloadLength = afterKind - REQUEST_HEADER_BYTES,
        )
    }

    private fun readResponse(input: ByteBuf, start: Int, afterKind: Int) {
        if (afterKind < RESPONSE_HEADER_BYTES) violation(input, "RESPONSE frame is shorter than its header")
        visitor.onResponse(
            requestId = input.getInt(start),
            frame = input,
            payloadIndex = start + RESPONSE_HEADER_BYTES,
            payloadLength = afterKind - RESPONSE_HEADER_BYTES,
        )
    }

    private fun readError(input: ByteBuf, start: Int, afterKind: Int) {
        if (afterKind < ERROR_HEADER_BYTES) violation(input, "ERROR frame is shorter than its header")
        val rawCode = input.getUnsignedByte(start + INT_BYTES).toInt()
        val code = ErrorCode.fromCode(rawCode) ?: violation(input, "unknown error code $rawCode")
        visitor.onError(
            requestId = input.getInt(start),
            code = code,
            message = input.toString(start + ERROR_HEADER_BYTES, afterKind - ERROR_HEADER_BYTES, Charsets.UTF_8),
        )
    }

    private fun readMessage(input: ByteBuf, start: Int, afterKind: Int) {
        if (afterKind < MESSAGE_HEADER_BYTES) violation(input, "MESSAGE frame is shorter than its header")
        visitor.onMessage(
            typeId = input.getInt(start),
            frame = input,
            payloadIndex = start + MESSAGE_HEADER_BYTES,
            payloadLength = afterKind - MESSAGE_HEADER_BYTES,
        )
    }

    private fun readGoAway(input: ByteBuf, start: Int, afterKind: Int) {
        if (afterKind != GOAWAY_HEADER_BYTES) violation(input, "GOAWAY frame length must be 2")
        val rawReason = input.getUnsignedByte(start).toInt()
        val reason = GoAwayReason.fromCode(rawReason) ?: violation(input, "unknown GOAWAY reason $rawReason")
        visitor.onGoAway(reason)
    }

    // A bad frame leaves no way to find the next one, so everything after it is dropped.
    private fun violation(input: ByteBuf, reason: String): Nothing {
        corrupted = true
        input.skipBytes(input.readableBytes())
        throw CorruptedFrameException(reason)
    }

    private companion object {
        const val BYTE_BYTES = 1
        const val SHORT_BYTES = 2
        const val INT_BYTES = 4
        const val LENGTH_BYTES = INT_BYTES
        const val KIND_BYTES = BYTE_BYTES
        const val REGISTER_HEADER_BYTES = SHORT_BYTES + INT_BYTES + INT_BYTES
        const val REQUEST_HEADER_BYTES = INT_BYTES + INT_BYTES
        const val RESPONSE_HEADER_BYTES = INT_BYTES
        const val ERROR_HEADER_BYTES = INT_BYTES + BYTE_BYTES
        const val MESSAGE_HEADER_BYTES = INT_BYTES
        const val GOAWAY_HEADER_BYTES = BYTE_BYTES
    }
}
