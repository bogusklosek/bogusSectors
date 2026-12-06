package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.ErrorCode

// Stackless: created on the I/O thread, where a stack trace would not show the caller.
sealed class PacketException(message: String) : RuntimeException(message, null, false, false)

class RequestTimeoutException(message: String) : PacketException(message)

class ConnectionClosedException(message: String) : PacketException(message)

/** The request never left this side, so the peer did not see it. */
class RequestNotSentException(message: String) : PacketException(message)

class OverloadedException(message: String) : PacketException(message)

class RemoteException(val code: ErrorCode, message: String) : PacketException(message)
