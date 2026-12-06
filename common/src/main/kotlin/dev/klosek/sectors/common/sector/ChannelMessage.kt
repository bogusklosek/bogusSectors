package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.types.BinaryData
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A plugin's message on [channel] for the sector [target], or for every other sector when null; the backend relays it as a [ChannelMessageDelivery]. */
@Serializable
@SerialName("sectors.channel.send")
data class ChannelMessageSend(
    val channel: String,
    val payload: BinaryData,
    val target: String? = null,
) : Message

/** A [ChannelMessageSend] relayed by the backend; [source] is the id of the sector that sent it. */
@Serializable
@SerialName("sectors.channel.delivery")
data class ChannelMessageDelivery(
    val channel: String,
    val payload: BinaryData,
    val source: String,
) : Message
