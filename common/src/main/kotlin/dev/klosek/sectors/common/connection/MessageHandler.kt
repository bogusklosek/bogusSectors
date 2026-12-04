package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.Message

/** Runs on the handler executor. An exception is logged and the connection stays open. */
fun interface MessageHandler<M : Message> {
    fun handle(message: M, connection: Connection)
}
