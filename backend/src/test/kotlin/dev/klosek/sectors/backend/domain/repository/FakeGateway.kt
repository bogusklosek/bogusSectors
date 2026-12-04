package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.Request
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal class FakeGateway(val serial: Int) : ClientGateway {
    private val open = AtomicBoolean(true)
    val replacedCalls = AtomicInteger()

    override val isOpen: Boolean
        get() = open.get()

    override fun disconnectReplaced() {
        replacedCalls.incrementAndGet()
        open.set(false)
    }

    override fun <R : Any> request(request: Request<R>): CompletableFuture<R> =
        throw UnsupportedOperationException("FakeGateway does not send")

    override fun send(message: Message): Boolean =
        throw UnsupportedOperationException("FakeGateway does not send")

    fun close() {
        open.set(false)
    }
}
