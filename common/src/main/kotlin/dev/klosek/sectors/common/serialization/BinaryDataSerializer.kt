package dev.klosek.sectors.common.serialization

import dev.klosek.sectors.common.types.BinaryData
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ByteArraySerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object BinaryDataSerializer : KSerializer<BinaryData> {

    private val delegate = ByteArraySerializer()

    override val descriptor: SerialDescriptor =
        SerialDescriptor("BinaryData", delegate.descriptor)

    override fun serialize(encoder: Encoder, value: BinaryData) {
        encoder.encodeSerializableValue(delegate, value.value)
    }

    override fun deserialize(decoder: Decoder): BinaryData {
        return BinaryData(decoder.decodeSerializableValue(delegate))
    }
}