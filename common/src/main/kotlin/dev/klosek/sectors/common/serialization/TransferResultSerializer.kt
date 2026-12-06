package dev.klosek.sectors.common.serialization

import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object TransferResultSerializer : KSerializer<TransferResult> {

    @Serializable
    private enum class Type {
        ACCEPTED,
        CANCELLED,
        REFUSED,
    }

    @Serializable
    private data class Surrogate(
        val type: Type,
        val refuseReason: TransferRefusedReason? = null,
    )

    private val serializer = Surrogate.serializer()

    override val descriptor = serializer.descriptor

    override fun serialize(
        encoder: Encoder,
        value: TransferResult,
    ) {
        val surrogate = when (value) {

            TransferResult.Accepted ->
                Surrogate(Type.ACCEPTED)

            TransferResult.Cancelled ->
                Surrogate(Type.CANCELLED)

            is TransferResult.Refused ->
                Surrogate(
                    Type.REFUSED,
                    refuseReason = value.reason,
                )
        }

        encoder.encodeSerializableValue(serializer, surrogate)
    }

    override fun deserialize(decoder: Decoder): TransferResult {
        val surrogate = decoder.decodeSerializableValue(serializer)

        return when (surrogate.type) {
            Type.ACCEPTED -> TransferResult.Accepted
            Type.CANCELLED -> TransferResult.Cancelled
            Type.REFUSED -> TransferResult.Refused(
                surrogate.refuseReason
                    ?: throw SerializationException(
                        "Missing reason for refused transfer"
                    )
            )
        }
    }
}