package dev.klosek.sectors.backend.infra.api.packet

import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.Request
import java.util.concurrent.CompletableFuture

class ConnectionGateway(private val connection: Connection) : ClientGateway {
    override val isOpen: Boolean
        get() = connection.isOpen

    override fun disconnectReplaced() {
        connection.close(GoAwayReason.REPLACED)
    }

    override fun <R : Any> request(request: Request<R>): CompletableFuture<R> = connection.request(request)

    override fun send(message: Message): Boolean = connection.send(message)

    override fun equals(other: Any?): Boolean = other is ConnectionGateway && other.connection === connection

    override fun hashCode(): Int = System.identityHashCode(connection)
}
