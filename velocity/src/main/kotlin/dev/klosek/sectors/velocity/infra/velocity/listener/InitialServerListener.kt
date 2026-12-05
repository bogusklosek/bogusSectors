package dev.klosek.sectors.velocity.infra.velocity.listener

import com.velocitypowered.api.event.EventTask
import com.velocitypowered.api.event.Subscribe
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent
import com.velocitypowered.api.proxy.ProxyServer
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.sector.PlayerRouteRequest
import org.slf4j.Logger

class InitialServerListener(
    private val proxy: ProxyServer,
    private val client: BackendClient,
    private val logger: Logger,
) {
    @Subscribe
    fun onChooseInitialServer(event: PlayerChooseInitialServerEvent): EventTask =
        EventTask.resumeWhenComplete(
            client.request(PlayerRouteRequest(event.player.uniqueId)).handle { response, failure ->
                if (failure != null) logger.warn("Route request failed for {}: {}", event.player.uniqueId, failure.toString())
                val sector = response?.sector
                val server = sector?.let { proxy.getServer(it).orElse(null) }
                if (sector != null && server == null) logger.warn("Backend routed {} to {}, which is not a server on this proxy", event.player.uniqueId, sector)
                // No initial server makes Velocity disconnect the player instead of guessing a sector from its try list.
                event.setInitialServer(server)
            },
        )
}
