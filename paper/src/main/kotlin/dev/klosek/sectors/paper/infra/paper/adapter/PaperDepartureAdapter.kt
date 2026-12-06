package dev.klosek.sectors.paper.infra.paper.adapter

import dev.klosek.sectors.api.event.PlayerLeaveSectorEvent
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.paper.domain.exception.PlayerNotOnlineException
import dev.klosek.sectors.paper.domain.repository.DepartureGateway
import dev.klosek.sectors.paper.infra.paper.api.toApi
import org.bukkit.Server
import java.util.UUID

class PaperDepartureAdapter(
    private val server: Server,
) : DepartureGateway {

    override fun allowDeparture(playerId: UUID, cause: TransferCause): Boolean {
        val player = server.getPlayer(playerId) ?: throw PlayerNotOnlineException(playerId)
        return PlayerLeaveSectorEvent(player, cause.toApi()).callEvent()
    }
}
