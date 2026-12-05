package dev.klosek.sectors.common.types

import dev.klosek.sectors.common.serialization.BinaryDataSerializer
import kotlinx.serialization.Serializable

@Serializable(with = BinaryDataSerializer::class)
class BinaryData(value: ByteArray) {

    private val bytes = value.copyOf()

    val value: ByteArray
        get() = bytes.copyOf()

    val size: Int
        get() = bytes.size

    override fun equals(other: Any?): Boolean =
        other is BinaryData &&
                bytes.contentEquals(other.bytes)

    override fun hashCode(): Int =
        bytes.contentHashCode()

    override fun toString(): String =
        "BinaryData(size=$size)"
}