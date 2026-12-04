package dev.klosek.sectors.common.protocol

internal enum class FrameKind(val code: Int) {
    REGISTER(1),
    REQUEST(2),
    RESPONSE(3),
    ERROR(4),
    MESSAGE(5),
    PING(6),
    PONG(7),
    GOAWAY(8),
}
