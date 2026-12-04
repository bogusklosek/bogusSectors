package dev.klosek.sectors.common.protocol

import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.PooledByteBufAllocator
import io.netty.channel.embedded.EmbeddedChannel
import io.netty.handler.codec.CorruptedFrameException
import java.util.HexFormat
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

internal const val TEST_MAX_FRAME_BYTES = 1024

internal fun encodedBytes(write: (ByteBuf) -> Unit): ByteArray {
    val out = PooledByteBufAllocator.DEFAULT.buffer()
    try {
        write(out)
        return ByteBufUtil.getBytes(out)
    } finally {
        out.release()
    }
}

internal fun hexBytes(hex: String): ByteArray = HexFormat.of().parseHex(hex.replace(" ", ""))

internal fun ByteArray.asText(): String = String(this, Charsets.ISO_8859_1)

internal sealed interface RecordedFrame

internal data class RegisterFrame(val version: Int, val requestId: Int, val typeId: Int, val payload: String) : RecordedFrame

internal data class RequestFrame(val requestId: Int, val typeId: Int, val payload: String) : RecordedFrame

internal data class ResponseFrame(val requestId: Int, val payload: String) : RecordedFrame

internal data class ErrorFrame(val requestId: Int, val code: ErrorCode, val message: String) : RecordedFrame

internal data class MessageFrame(val typeId: Int, val payload: String) : RecordedFrame

internal data object PingFrame : RecordedFrame

internal data object PongFrame : RecordedFrame

internal data class GoAwayFrame(val reason: GoAwayReason) : RecordedFrame

internal class RecordingFrameVisitor : FrameVisitor {
    val events = mutableListOf<RecordedFrame>()

    override fun onRegister(version: Int, requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        events += RegisterFrame(
            version = version,
            requestId = requestId,
            typeId = typeId,
            payload = frame.payloadText(payloadIndex, payloadLength),
        )
    }

    override fun onRequest(requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        events += RequestFrame(requestId = requestId, typeId = typeId, payload = frame.payloadText(payloadIndex, payloadLength))
    }

    override fun onResponse(requestId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        events += ResponseFrame(requestId = requestId, payload = frame.payloadText(payloadIndex, payloadLength))
    }

    override fun onError(requestId: Int, code: ErrorCode, message: String) {
        events += ErrorFrame(requestId = requestId, code = code, message = message)
    }

    override fun onMessage(typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        events += MessageFrame(typeId = typeId, payload = frame.payloadText(payloadIndex, payloadLength))
    }

    override fun onPing() {
        events += PingFrame
    }

    override fun onPong() {
        events += PongFrame
    }

    override fun onGoAway(reason: GoAwayReason) {
        events += GoAwayFrame(reason = reason)
    }

    private fun ByteBuf.payloadText(index: Int, length: Int): String = toString(index, length, Charsets.ISO_8859_1)
}

class FrameDecoderTest {
    private val visitor = RecordingFrameVisitor()
    private val channel = EmbeddedChannel(FrameDecoder(maxFrameBytes = TEST_MAX_FRAME_BYTES, visitor = visitor))
    private val validPing = encodedBytes { EnvelopeCodec.writePing(out = it) }

    @AfterTest
    fun finishChannel() {
        channel.finishAndReleaseAll()
    }

    @Test
    fun coalescedFramesAreDeliveredInOrder() {
        val out = channel.alloc().buffer()
        EnvelopeCodec.writeRequest(out = out, requestId = 1, typeId = 10, payload = byteArrayOf(1, 2))
        EnvelopeCodec.writePing(out = out)
        EnvelopeCodec.writeMessage(out = out, typeId = 20, payload = byteArrayOf(3))
        channel.writeInbound(out)

        assertEquals(
            expected = listOf(
                RequestFrame(requestId = 1, typeId = 10, payload = byteArrayOf(1, 2).asText()),
                PingFrame,
                MessageFrame(typeId = 20, payload = byteArrayOf(3).asText()),
            ),
            actual = visitor.events,
        )
    }

    @Test
    fun frameFedOneByteAtATimeIsDeliveredOnce() {
        val payload = ByteArray(121) { it.toByte() }
        val frame = encodedBytes { EnvelopeCodec.writeResponse(out = it, requestId = 7, payload = payload) }

        for (byte in frame) {
            channel.feed(byteArrayOf(byte))
        }

        assertEquals(expected = listOf<RecordedFrame>(ResponseFrame(requestId = 7, payload = payload.asText())), actual = visitor.events)
    }

    @Test
    fun truncatedFrameAtCloseIsDroppedSilently() {
        val frame = encodedBytes {
            EnvelopeCodec.writeRequest(out = it, requestId = 1, typeId = 2, payload = byteArrayOf(9, 9, 9))
        }

        channel.feed(frame.copyOf(frame.size - 1))

        assertFalse(channel.finish())
        assertEquals(expected = emptyList<RecordedFrame>(), actual = visitor.events)
    }

    @Test
    fun frameOfExactlyMaxFrameBytesIsAccepted() {
        val payload = ByteArray(TEST_MAX_FRAME_BYTES - 9) { it.toByte() }
        val frame = encodedBytes { EnvelopeCodec.writeRequest(out = it, requestId = 1, typeId = 2, payload = payload) }
        assertEquals(expected = TEST_MAX_FRAME_BYTES + 4, actual = frame.size)

        channel.feed(frame)

        assertEquals(expected = listOf<RecordedFrame>(RequestFrame(requestId = 1, typeId = 2, payload = payload.asText())), actual = visitor.events)
    }

    @Test
    fun lengthAboveMaxIsRejectedBeforeTheBodyArrives() {
        // 00 00 04 01 is length 1025, one more than the maximum; no body follows.
        assertFailsWith<CorruptedFrameException> { channel.feed(hexBytes("00 00 04 01")) }
        channel.feed(validPing)
        assertEquals(expected = emptyList<RecordedFrame>(), actual = visitor.events)
    }

    @Test
    fun zeroLengthIsRejected() {
        assertViolation(hexBytes("00 00 00 00"))
    }

    @Test
    fun negativeLengthIsRejected() {
        assertViolation(hexBytes("ff ff ff ff"))
    }

    @Test
    fun unknownKindIsRejected() {
        assertViolation(hexBytes("00 00 00 01 2a"))
    }

    @Test
    fun requestShorterThanItsHeaderIsRejected() {
        assertViolation(hexBytes("00 00 00 05 02 00 00 00 01"))
    }

    @Test
    fun pingWithBodyIsRejected() {
        assertViolation(hexBytes("00 00 00 02 06 00"))
    }

    @Test
    fun goAwayWithLengthOneIsRejected() {
        assertViolation(hexBytes("00 00 00 01 08"))
    }

    @Test
    fun unknownErrorCodeIsRejected() {
        assertViolation(hexBytes("00 00 00 06 04 00 00 00 01 63"))
    }

    @Test
    fun unknownGoAwayReasonIsRejected() {
        assertViolation(hexBytes("00 00 00 02 08 09"))
    }

    private fun assertViolation(frame: ByteArray) {
        assertFailsWith<CorruptedFrameException> { channel.feed(frame + validPing) }
        channel.feed(validPing)
        assertEquals(expected = emptyList<RecordedFrame>(), actual = visitor.events)
    }

    private fun EmbeddedChannel.feed(bytes: ByteArray): Boolean = writeInbound(alloc().buffer().writeBytes(bytes))
}
