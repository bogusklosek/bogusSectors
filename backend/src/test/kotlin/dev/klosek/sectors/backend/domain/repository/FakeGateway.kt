package dev.klosek.sectors.backend.domain.repository

import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.Request
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal class FakeGateway(
    val serial: Int,
    private val onRequest: ((Request<*>) -> Any)? = null,
) : ClientGateway {
    private val open = AtomicBoolean(true)
    val replacedCalls = AtomicInteger()
    val sent = mutableListOf<Message>()

    override val isOpen: Boolean
        get() = open.get()

    override fun disconnectReplaced() {
        replacedCalls.incrementAndGet()
        open.set(false)
    }

    // A throwing answer fails the future, as a real connection does.
    @Suppress("UNCHECKED_CAST")
    override fun <R : Any> request(request: Request<R>): CompletableFuture<R> {
        val answer = onRequest ?: throw UnsupportedOperationException("FakeGateway does not send")
        return try {
            CompletableFuture.completedFuture(answer(request) as R)
        } catch (failure: RuntimeException) {
            CompletableFuture.failedFuture(failure)
        }
    }

    override fun send(message: Message): Boolean {
        if (!isOpen) return false
        sent += message
        return true
    }

    fun close() {
        open.set(false)
    }
}
