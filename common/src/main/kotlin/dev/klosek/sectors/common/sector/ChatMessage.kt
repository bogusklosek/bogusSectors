package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.protocol.Message
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A chat line said on a sector, as Adventure component JSON; the backend passes it on unchanged to every other sector. */
@Serializable
@SerialName("sectors.chat.message")
data class ChatMessage(
    val component: String,
) : Message
