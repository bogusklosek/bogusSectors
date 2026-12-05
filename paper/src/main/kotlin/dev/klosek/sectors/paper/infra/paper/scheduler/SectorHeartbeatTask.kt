package dev.klosek.sectors.paper.infra.paper.scheduler

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.sector.SectorHeartbeat
import org.bukkit.Server

class SectorHeartbeatTask(
    private val server: Server,
    private val client: BackendClient,
) : Runnable {

    override fun run() {
        client.send(
            SectorHeartbeat(
                onlinePlayers = server.onlinePlayers.size,
                mspt = server.averageTickTime,
            ),
        )
    }
}
