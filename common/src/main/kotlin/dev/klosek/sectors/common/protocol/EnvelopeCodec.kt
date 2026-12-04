package dev.klosek.sectors.common.protocol

import io.netty.buffer.ByteBuf

/** Each function writes one complete frame, length prefix included, at the writer index of `out`. */
object EnvelopeCodec {
    private const val MAX_VERSION = 0xFFFF
    private const val MAX_ERROR_MESSAGE_BYTES = 256

    fun writeRegister(out: ByteBuf, version: Int, requestId: Int, typeId: Int, payload: ByteArray) {
        require(version in 0..MAX_VERSION) { "version must fit in u16, was $version" }
        out.writeInt(1 + 2 + 4 + 4 + payload.size)
        out.writeByte(FrameKind.REGISTER.code)
        out.writeShort(version)
        out.writeInt(requestId)
        out.writeInt(typeId)
        out.writeBytes(payload)
    }

    fun writeRequest(out: ByteBuf, requestId: Int, typeId: Int, payload: ByteArray) {
        out.writeInt(1 + 4 + 4 + payload.size)
        out.writeByte(FrameKind.REQUEST.code)
        out.writeInt(requestId)
        out.writeInt(typeId)
        out.writeBytes(payload)
    }

    fun writeResponse(out: ByteBuf, requestId: Int, payload: ByteArray) {
        out.writeInt(1 + 4 + payload.size)
        out.writeByte(FrameKind.RESPONSE.code)
        out.writeInt(requestId)
        out.writeBytes(payload)
    }

    fun writeError(out: ByteBuf, requestId: Int, code: ErrorCode, message: String) {
        val bytes = message.toByteArray(Charsets.UTF_8)
        val size = utf8PrefixLength(bytes, MAX_ERROR_MESSAGE_BYTES)
        out.writeInt(1 + 4 + 1 + size)
        out.writeByte(FrameKind.ERROR.code)
        out.writeInt(requestId)
        out.writeByte(code.code)
        out.writeBytes(bytes, 0, size)
    }

    fun writeMessage(out: ByteBuf, typeId: Int, payload: ByteArray) {
        out.writeInt(1 + 4 + payload.size)
        out.writeByte(FrameKind.MESSAGE.code)
        out.writeInt(typeId)
        out.writeBytes(payload)
    }

    fun writePing(out: ByteBuf) {
        out.writeInt(1)
        out.writeByte(FrameKind.PING.code)
    }

    fun writePong(out: ByteBuf) {
        out.writeInt(1)
        out.writeByte(FrameKind.PONG.code)
    }

    fun writeGoAway(out: ByteBuf, reason: GoAwayReason) {
        out.writeInt(2)
        out.writeByte(FrameKind.GOAWAY.code)
        out.writeByte(reason.code)
    }

    private fun utf8PrefixLength(bytes: ByteArray, maxBytes: Int): Int {
        if (bytes.size <= maxBytes) return bytes.size
        var end = maxBytes
        // A continuation byte (10xxxxxx) at the cut means the character straddles it: back up to its lead byte.
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
        return end
    }
}
