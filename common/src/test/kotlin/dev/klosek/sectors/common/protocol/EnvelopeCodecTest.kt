package dev.klosek.sectors.common.protocol

import io.netty.buffer.ByteBuf
import io.netty.channel.embedded.EmbeddedChannel
import java.util.HexFormat
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EnvelopeCodecTest {
    private val visitor = RecordingFrameVisitor()
    private val channel = EmbeddedChannel(FrameDecoder(maxFrameBytes = TEST_MAX_FRAME_BYTES, visitor = visitor))
    private val payload = ByteArray(121) { it.toByte() }
    private val nonAscii = "Błąd: zażółć gęślą jaźń ✓"

    @AfterTest
    fun finishChannel() {
        channel.finishAndReleaseAll()
    }

    @Test
    fun registerRoundTripsWithVersionBoundary() {
        assertEquals(
            expected = listOf(RegisterFrame(version = 65535, requestId = -2, typeId = Int.MAX_VALUE, payload = payload.asText())),
            actual = decoded {
                EnvelopeCodec.writeRegister(out = it, version = 65535, requestId = -2, typeId = Int.MAX_VALUE, payload = payload)
            },
        )
        assertEquals(
            expected = listOf(RegisterFrame(version = 0, requestId = 0, typeId = 0, payload = "")),
            actual = decoded {
                EnvelopeCodec.writeRegister(out = it, version = 0, requestId = 0, typeId = 0, payload = ByteArray(0))
            },
        )
    }

    @Test
    fun requestAndResponseRoundTrip() {
        for (body in listOf(ByteArray(0), payload)) {
            assertEquals(
                expected = listOf(RequestFrame(requestId = -1, typeId = 42, payload = body.asText())),
                actual = decoded { EnvelopeCodec.writeRequest(out = it, requestId = -1, typeId = 42, payload = body) },
            )
            assertEquals(
                expected = listOf(ResponseFrame(requestId = 9, payload = body.asText())),
                actual = decoded { EnvelopeCodec.writeResponse(out = it, requestId = 9, payload = body) },
            )
        }
    }

    @Test
    fun messageRoundTrip() {
        for (body in listOf(ByteArray(0), payload)) {
            assertEquals(
                expected = listOf(MessageFrame(typeId = 7, payload = body.asText())),
                actual = decoded { EnvelopeCodec.writeMessage(out = it, typeId = 7, payload = body) },
            )
        }
    }

    @Test
    fun errorRoundTripsEveryCodeWithNonAsciiMessage() {
        for (code in ErrorCode.entries) {
            assertEquals(
                expected = listOf(ErrorFrame(requestId = 3, code = code, message = nonAscii)),
                actual = decoded { EnvelopeCodec.writeError(out = it, requestId = 3, code = code, message = nonAscii) },
            )
        }
    }

    @Test
    fun pingPongAndGoAwayRoundTrip() {
        assertEquals(expected = listOf(PingFrame), actual = decoded { EnvelopeCodec.writePing(out = it) })
        assertEquals(expected = listOf(PongFrame), actual = decoded { EnvelopeCodec.writePong(out = it) })
        for (reason in GoAwayReason.entries) {
            assertEquals(
                expected = listOf(GoAwayFrame(reason = reason)),
                actual = decoded { EnvelopeCodec.writeGoAway(out = it, reason = reason) },
            )
        }
    }

    @Test
    fun errorMessageIsCutToAtMost256BytesOnWholeCharacters() {
        assertEquals(
            expected = listOf(ErrorFrame(requestId = 1, code = ErrorCode.HANDLER_FAILED, message = "a".repeat(256))),
            actual = decoded {
                EnvelopeCodec.writeError(out = it, requestId = 1, code = ErrorCode.HANDLER_FAILED, message = "a".repeat(300))
            },
        )
        // Byte 256 is the second byte of an 'ż' (2 bytes each), so the cut backs up to byte 255.
        assertEquals(
            expected = listOf(ErrorFrame(requestId = 1, code = ErrorCode.HANDLER_FAILED, message = "a" + "ż".repeat(127))),
            actual = decoded {
                EnvelopeCodec.writeError(out = it, requestId = 1, code = ErrorCode.HANDLER_FAILED, message = "a" + "ż".repeat(200))
            },
        )
    }

    @Test
    fun versionMustFitUnsignedShort() {
        val out = channel.alloc().buffer()
        try {
            assertFailsWith<IllegalArgumentException> {
                EnvelopeCodec.writeRegister(out = out, version = 65536, requestId = 1, typeId = 1, payload = ByteArray(0))
            }
        } finally {
            out.release()
        }
    }

    @Test
    fun wireBytesFollowTheFormatTable() {
        val hex = HexFormat.of()
        assertEquals(expected = "0000000106", actual = hex.formatHex(encodedBytes { EnvelopeCodec.writePing(out = it) }))
        assertEquals(expected = "000000020802", actual = hex.formatHex(encodedBytes { EnvelopeCodec.writeGoAway(out = it, reason = GoAwayReason.REPLACED) }))
        assertEquals(
            expected = "0000000a02000000010000000209",
            actual = hex.formatHex(
                encodedBytes { EnvelopeCodec.writeRequest(out = it, requestId = 1, typeId = 2, payload = byteArrayOf(9)) },
            ),
        )
        assertEquals(
            expected = "000000080400000001056869",
            actual = hex.formatHex(
                encodedBytes { EnvelopeCodec.writeError(out = it, requestId = 1, code = ErrorCode.OVERLOADED, message = "hi") },
            ),
        )
    }

    private fun decoded(write: (ByteBuf) -> Unit): List<RecordedFrame> {
        visitor.events.clear()
        val out = channel.alloc().buffer()
        write(out)
        channel.writeInbound(out)
        return visitor.events.toList()
    }
}
