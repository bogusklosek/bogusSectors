package dev.klosek.sectors.common.protocol

import io.netty.buffer.ByteBuf

/** The payload is `frame[payloadIndex, payloadIndex + payloadLength)`; `frame` must not be retained after the call. */
interface FrameVisitor {
    fun onRegister(version: Int, requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int)
    fun onRequest(requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int)
    fun onResponse(requestId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int)
    fun onError(requestId: Int, code: ErrorCode, message: String)
    fun onMessage(typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int)
    fun onPing()
    fun onPong()
    fun onGoAway(reason: GoAwayReason)
}
