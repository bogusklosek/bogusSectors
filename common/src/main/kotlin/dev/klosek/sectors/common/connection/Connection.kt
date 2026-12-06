package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.protocol.RequestType
import kotlinx.serialization.protobuf.ProtoBuf
import java.net.SocketAddress
import java.util.concurrent.CompletableFuture

class Connection internal constructor(private val owner: ConnectionHandler) {
    val isOpen: Boolean
        get() = owner.isOpen

    val remoteAddress: SocketAddress
        get() = owner.remoteAddress

    /** Approximate: written on the event loop, read from any thread. */
    val pendingRequests: Int
        get() = owner.pendingRequests

    @Volatile
    internal var receivedGoAway: GoAwayReason? = null

    /**
     * Completes on this connection's I/O thread: never block in a dependent stage; continue with `*Async(executor)`.
     * Timeouts resolve in 100 ms steps. Fails with [RequestNotSentException] or [OverloadedException] when the request was never
     * sent, and with [ConnectionClosedException] when it was sent and the connection closed before the answer.
     */
    fun <R : Any> request(request: Request<R>): CompletableFuture<R> = submit(request, isRegister = false)

    internal fun <R : Any> register(request: Request<R>): CompletableFuture<R> = submit(request, isRegister = true)

    /** Fire-and-forget. False: not queued (closed, or over the high watermark); true means queued, not delivered. */
    fun send(message: Message): Boolean {
        val type = owner.packets.byClass(message.javaClass) as? MessageType<*>
        require(type != null) { "${message.javaClass.name} is not a message type in the catalog" }
        if (!isOpen || !owner.hasCapacity()) return false
        // The catalog keys every message by its own class, so this type is the one for the message's class.
        @Suppress("UNCHECKED_CAST")
        val typed = type as MessageType<Message>
        val frame = OutboundFrame.Message(
            typeId = typed.typeId,
            payload = ProtoBuf.encodeToByteArray(typed.serializer, message),
        )
        require(frame.fits(owner.maxFrameBytes)) { "${message.javaClass.name} does not fit the frame limit of ${owner.maxFrameBytes} bytes" }
        owner.enqueue(frame)
        return true
    }

    fun close(reason: GoAwayReason = GoAwayReason.SHUTDOWN) {
        owner.closeGracefully(reason)
    }

    private fun <R : Any> submit(request: Request<R>, isRegister: Boolean): CompletableFuture<R> {
        if (!isOpen) return CompletableFuture.failedFuture(owner.notSentException)
        if (!isRegister && !owner.hasCapacity()) {
            return CompletableFuture.failedFuture(OverloadedException("connection to ${owner.peer()} is over its write watermark"))
        }
        val packet = owner.packets.byClass(request.javaClass) as? RequestType<*, *>
            ?: return CompletableFuture.failedFuture(
                IllegalArgumentException("${request.javaClass.name} is not a request type in the catalog"),
            )
        // The catalog keys every request by its own class, so this type is the one for the request's class.
        @Suppress("UNCHECKED_CAST")
        val type = packet as RequestType<Request<R>, R>
        val payload = ProtoBuf.encodeToByteArray(type.requestSerializer, request)
        val future = CompletableFuture<R>()
        val frame = OutboundFrame.Request(
            typeId = type.typeId,
            responseSerializer = type.responseSerializer,
            payload = payload,
            future = future,
            isRegister = isRegister,
        )
        if (!frame.fits(owner.maxFrameBytes)) {
            return CompletableFuture.failedFuture(
                IllegalArgumentException("${request.javaClass.name} payload of ${payload.size} bytes does not fit the frame limit of ${owner.maxFrameBytes} bytes"),
            )
        }
        owner.enqueue(frame)
        return future
    }
}
