package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.RegistrationResponse
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.protocol.RequestType
import io.netty.util.collection.IntObjectHashMap
import kotlinx.serialization.protobuf.ProtoBuf
import java.util.concurrent.CompletableFuture
import kotlin.reflect.KClass

class PacketHandlers private constructor(
    private val requests: IntObjectHashMap<RequestBinding<*, *>>,
    private val messages: IntObjectHashMap<MessageBinding<*>>,
) {
    class Builder(private val packets: PacketTypes) {
        private val requests = IntObjectHashMap<RequestBinding<*, *>>()
        private val messages = IntObjectHashMap<MessageBinding<*>>()

        fun <Req : Request<Res>, Res : Any> onRequest(type: KClass<Req>, handler: RequestHandler<Req, Res>): Builder {
            val packet = catalogEntry(type)
            require(packet is RequestType<*, *>) { "${type.java.name} is a message, not a request" }
            require(requests[packet.typeId] == null) { "${type.java.name} already has a handler" }
            requests.put(packet.typeId, RequestBinding(unchecked<RequestType<Req, Res>>(packet), handler))
            return this
        }

        fun <M : Message> onMessage(type: KClass<M>, handler: MessageHandler<M>): Builder {
            val packet = catalogEntry(type)
            require(packet is MessageType<*>) { "${type.java.name} is a request, not a message" }
            require(messages[packet.typeId] == null) { "${type.java.name} already has a handler" }
            messages.put(packet.typeId, MessageBinding(unchecked<MessageType<M>>(packet), handler))
            return this
        }

        fun build(): PacketHandlers = PacketHandlers(requests, messages)

        private fun catalogEntry(type: KClass<*>): PacketType {
            val packet = packets.byClass(type.java)
            require(packet != null) { "${type.java.name} is not in the packet catalog" }
            return packet
        }
    }

    internal fun requestBinding(typeId: Int): RequestBinding<*, *>? = requests.get(typeId)

    internal fun messageBinding(typeId: Int): MessageBinding<*>? = messages.get(typeId)
}

// The catalog keys every packet by its own class, so the type found for a class is the one its handler was written for.
@Suppress("UNCHECKED_CAST")
private fun <T : PacketType> unchecked(packet: PacketType): T = packet as T

internal class RequestBinding<Req : Request<Res>, Res : Any>(
    private val type: RequestType<Req, Res>,
    private val handler: RequestHandler<Req, Res>,
) {
    val isRegistration: Boolean = type.isRegistration

    // Runs on the handler executor. A request that does not decode fails with MalformedPayloadException.
    fun handle(payload: ByteArray, connection: Connection): CompletableFuture<Res> {
        val request = try {
            ProtoBuf.decodeFromByteArray(type.requestSerializer, payload)
        } catch (failure: Exception) {
            return CompletableFuture.failedFuture(MalformedPayloadException(failure))
        }
        return try {
            handler.handle(request, connection)
        } catch (failure: Throwable) {
            CompletableFuture.failedFuture(failure)
        }
    }

    // Runs on the thread that completes the handler's future, which is not always the handler executor.
    fun responseOf(requestId: Int, value: Res): OutboundFrame.Response =
        OutboundFrame.Response(
            requestId = requestId,
            payload = ProtoBuf.encodeToByteArray(type.responseSerializer, value),
            registration = registrationOf(value),
        )

    private fun registrationOf(response: Res): Boolean? =
        if (isRegistration) (response as RegistrationResponse).accepted else null
}

internal class MessageBinding<M : Message>(
    private val type: MessageType<M>,
    private val handler: MessageHandler<M>,
) {
    // Runs on the handler executor. Throws when the payload does not decode or the handler fails.
    fun deliver(payload: ByteArray, connection: Connection) {
        handler.handle(ProtoBuf.decodeFromByteArray(type.serializer, payload), connection)
    }
}

internal class MalformedPayloadException(cause: Throwable) : RuntimeException(cause)
