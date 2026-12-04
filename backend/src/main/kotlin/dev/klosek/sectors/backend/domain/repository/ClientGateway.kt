package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.Request
import java.util.concurrent.CompletableFuture

/** Equality must identify one connection: the repositories key their entries by gateway. */
interface ClientGateway {
    val isOpen: Boolean

    /** Tells the peer that another session took its id, then closes. */
    fun disconnectReplaced()

    /** Completes on the Netty I/O thread: never block in its callbacks. Fails fast when closed or over the write watermark. */
    fun <R : Any> request(request: Request<R>): CompletableFuture<R>

    /** Fire-and-forget: false when not queued (closed or over the write watermark); true means queued, not delivered. */
    fun send(message: Message): Boolean
}
