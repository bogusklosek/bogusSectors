package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.paper.domain.repository.ChatGateway
import io.papermc.paper.event.player.AsyncChatEvent
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener

class ChatSyncListener(
    private val chat: ChatGateway,
    private val console: Audience,
) : Listener {

    // MONITOR, so the message leaves as the chat plugins formatted it, and not at all when one cancelled it.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onChat(event: AsyncChatEvent): Unit {
        val player = event.player
        val rendered = event.renderer().render(player, player.displayName(), event.message(), console)
        chat.broadcast(GsonComponentSerializer.gson().serialize(rendered))
    }
}
