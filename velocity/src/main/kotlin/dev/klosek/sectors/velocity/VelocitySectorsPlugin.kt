package dev.klosek.sectors.velocity

import com.google.inject.Inject
import com.velocitypowered.api.event.EventTask
import com.velocitypowered.api.event.Subscribe
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent
import com.velocitypowered.api.plugin.annotation.DataDirectory
import com.velocitypowered.api.proxy.ProxyServer
import dev.klosek.paperink.core.config.ConfigManager
import dev.klosek.sectors.common.SectorsProtocol
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.sector.PlayerFindByIdRequest
import dev.klosek.sectors.common.sector.PlayerFindByNameRequest
import dev.klosek.sectors.common.transfer.ProxyMovePlayerRequest
import dev.klosek.sectors.velocity.infra.config.ProxyConfig
import dev.klosek.sectors.velocity.infra.config.toBackendClientSettings
import dev.klosek.sectors.velocity.infra.config.toComponent
import dev.klosek.sectors.velocity.infra.velocity.adapter.ProxyMovePlayerHandler
import dev.klosek.sectors.velocity.infra.velocity.adapter.toFindResponse
import dev.klosek.sectors.velocity.infra.velocity.listener.InitialServerListener
import dev.klosek.sectors.velocity.infra.velocity.listener.SectorKickListener
import org.slf4j.Logger
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

class VelocitySectorsPlugin @Inject constructor(
    private val proxy: ProxyServer,
    @DataDirectory private val dataDirectory: Path,
    private val logger: Logger,
) {
    private var client: BackendClient? = null

    @Subscribe
    fun onProxyInitialize(event: ProxyInitializeEvent) {
        val config = ConfigManager(dataDirectory.toFile()).register<ProxyConfig>("config.yml")

        val packets = PacketTypes(SectorsProtocol.packetTypes)
        val backend = BackendClient(
            settings = config.server.toBackendClientSettings(dataDirectory),
            packets = packets,
            handlers = PacketHandlers.Builder(packets)
                .onRequest(ProxyMovePlayerRequest::class, ProxyMovePlayerHandler(proxy))
                .onRequest(PlayerFindByIdRequest::class) { request, _ ->
                    CompletableFuture.completedFuture(proxy.getPlayer(request.uuid).toFindResponse())
                }
                .onRequest(PlayerFindByNameRequest::class) { request, _ ->
                    CompletableFuture.completedFuture(proxy.getPlayer(request.name).toFindResponse())
                }
                .build(),
            registration = ProxyRegisterRequest,
        )
        backend.start()
        client = backend
        proxy.eventManager.register(this, InitialServerListener(proxy = proxy, client = backend, logger = logger))
        proxy.eventManager.register(this, SectorKickListener(config.messages.disconnected.toComponent()))
    }

    @Subscribe
    fun onProxyShutdown(event: ProxyShutdownEvent): EventTask =
        EventTask.resumeWhenComplete(client?.close() ?: CompletableFuture.completedFuture<Void>(null))
}
