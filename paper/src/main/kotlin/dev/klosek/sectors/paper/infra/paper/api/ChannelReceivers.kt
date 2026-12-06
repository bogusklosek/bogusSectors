package dev.klosek.sectors.paper.infra.paper.api

import dev.klosek.sectors.api.DataCodec
import dev.klosek.sectors.api.SectorsKey
import dev.klosek.sectors.common.sector.ChannelMessageDelivery
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.function.BiConsumer
import java.util.logging.Level
import java.util.logging.Logger

/** The channels plugins opened on this sector, and the hand-off of relayed messages to them on the server thread. */
class ChannelReceivers(
    private val serverThread: Executor,
    private val logger: Logger,
) {
    private val receivers = ConcurrentHashMap<String, (source: String, payload: ByteArray) -> Unit>()

    fun <T : Any> listen(key: SectorsKey, codec: DataCodec<T>, handler: BiConsumer<String, T>): Unit {
        val receiver = { source: String, payload: ByteArray -> handler.accept(source, codec.decode(payload)) }
        check(receivers.putIfAbsent(key.toString(), receiver) == null) { "channel $key is registered already" }
    }

    /** Runs on a packet handler thread. A message for a channel nobody opened here is dropped. */
    fun deliver(message: ChannelMessageDelivery): Unit {
        val receiver = receivers[message.channel] ?: return
        serverThread.execute {
            try {
                receiver(message.source, message.payload.value)
            } catch (exception: RuntimeException) {
                logger.log(Level.WARNING, "Channel ${message.channel} failed on a message from ${message.source}", exception)
            }
        }
    }
}
