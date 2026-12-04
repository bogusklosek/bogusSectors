package dev.klosek.sectors.common.protocol

import io.netty.util.collection.IntObjectHashMap

/** Validates the catalog on construction; read-only afterwards, so any thread may use it. */
class PacketTypes(types: Collection<PacketType>) {
    private val typesByClass = HashMap<Class<*>, PacketType>()
    private val typesById = IntObjectHashMap<PacketType>()

    init {
        for (type in types) {
            val packetClass = type.packetClass()
            val serialName = type.serialName()
            require(serialName != packetClass.kotlin.qualifiedName) {
                "${packetClass.name} has no @SerialName, so its serial name would be its class name"
            }
            require(packetClass !in typesByClass) { "${packetClass.name} is listed more than once" }
            val collision = typesById[type.typeId]
            require(collision == null) {
                "typeId ${type.typeId} of '$serialName' collides with '${collision?.serialName()}'"
            }
            typesByClass[packetClass] = type
            typesById.put(type.typeId, type)
        }
    }

    fun byClass(type: Class<*>): PacketType? = typesByClass[type]

    fun byId(typeId: Int): PacketType? = typesById[typeId]
}

private fun PacketType.packetClass(): Class<*> =
    when (this) {
        is RequestType<*, *> -> requestClass
        is MessageType<*> -> messageClass
    }

private fun PacketType.serialName(): String =
    when (this) {
        is RequestType<*, *> -> requestSerializer.descriptor.serialName
        is MessageType<*> -> serializer.descriptor.serialName
    }
