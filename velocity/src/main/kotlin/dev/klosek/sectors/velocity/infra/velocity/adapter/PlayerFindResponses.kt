package dev.klosek.sectors.velocity.infra.velocity.adapter

import com.velocitypowered.api.proxy.Player
import dev.klosek.sectors.common.sector.OnlinePlayer
import dev.klosek.sectors.common.sector.PlayerFindResponse
import java.util.Optional

/** The sector of a player looked up on this proxy. One still connecting to their first server is on no sector yet. */
fun Optional<Player>.toFindResponse(): PlayerFindResponse {
    val player = orElse(null) ?: return PlayerFindResponse()
    val server = player.currentServer.orElse(null) ?: return PlayerFindResponse()
    return PlayerFindResponse(player = OnlinePlayer(uuid = player.uniqueId, name = player.username, sector = server.serverInfo.name))
}
