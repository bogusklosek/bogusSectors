package dev.klosek.sectors.paper

import dev.klosek.paperink.core.config.ConfigManager
import dev.klosek.sectors.common.SectorsProtocol
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.paper.infra.config.PaperConfig
import dev.klosek.sectors.paper.infra.config.heartbeatPeriodTicks
import dev.klosek.sectors.paper.infra.config.toBackendClientSettings
import dev.klosek.sectors.paper.infra.config.toRegisterRequest
import dev.klosek.sectors.paper.infra.paper.scheduler.SectorHeartbeatTask
import org.bukkit.plugin.java.JavaPlugin

class PaperSectorsPlugin : JavaPlugin() {

    private var client: BackendClient? = null

    override fun onEnable() {
        val config = ConfigManager(dataFolder).register<PaperConfig>("config.yml")
        val world = server.getWorld(config.sector.world)
            ?: error("sector world '${config.sector.world}' is not loaded")

        val packets = PacketTypes(SectorsProtocol.packetTypes)
        val backendClient = BackendClient(
            settings = config.server.toBackendClientSettings(dataFolder.toPath()),
            packets = packets,
            handlers = PacketHandlers.Builder(packets).build(),
            registration = config.sector.toRegisterRequest(world.environment),
        )
        client = backendClient
        backendClient.start()

        server.scheduler.runTaskTimer(
            this,
            SectorHeartbeatTask(server, backendClient),
            0L,
            config.server.heartbeatPeriodTicks(),
        )
    }

    override fun onDisable() {
        client?.close()
    }
}
