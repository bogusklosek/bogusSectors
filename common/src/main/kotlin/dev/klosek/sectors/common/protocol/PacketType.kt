package dev.klosek.sectors.common.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

sealed interface PacketType {
    /** FNV-1a 32 of the packet's serial name: the id on the wire. */
    val typeId: Int
}

class RequestType<Req : Request<Res>, Res : Any>(
    val requestClass: Class<Req>,
    val responseClass: Class<Res>,
    val requestSerializer: KSerializer<Req>,
    val responseSerializer: KSerializer<Res>,
) : PacketType {
    override val typeId: Int = fnv1a32(requestSerializer.descriptor.serialName)

    val isRegistration: Boolean = RegistrationResponse::class.java.isAssignableFrom(responseClass)

    companion object {
        inline fun <reified Req : Request<Res>, reified Res : Any> of(): RequestType<Req, Res> =
            RequestType(
                requestClass = Req::class.java,
                responseClass = Res::class.java,
                requestSerializer = serializer<Req>(),
                responseSerializer = serializer<Res>(),
            )
    }
}

class MessageType<M : Message>(
    val messageClass: Class<M>,
    val serializer: KSerializer<M>,
) : PacketType {
    override val typeId: Int = fnv1a32(serializer.descriptor.serialName)

    companion object {
        inline fun <reified M : Message> of(): MessageType<M> =
            MessageType(
                messageClass = M::class.java,
                serializer = serializer<M>(),
            )
    }
}

internal fun fnv1a32(text: String): Int {
    var hash = 0x811c9dc5.toInt()
    for (byte in text.toByteArray(Charsets.UTF_8)) {
        hash = (hash xor (byte.toInt() and 0xff)) * 0x01000193
    }
    return hash
}
