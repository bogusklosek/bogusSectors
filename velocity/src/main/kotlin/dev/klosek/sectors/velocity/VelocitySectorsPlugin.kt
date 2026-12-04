package dev.klosek.sectors.velocity

import com.google.inject.Inject
import com.velocitypowered.api.event.EventTask
import com.velocitypowered.api.event.Subscribe
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent
import com.velocitypowered.api.plugin.annotation.DataDirectory
import dev.klosek.paperink.core.config.ConfigManager
import dev.klosek.sectors.common.SectorsProtocol
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.velocity.infra.config.ProxyConfig
import dev.klosek.sectors.velocity.infra.config.toBackendClientSettings
import java.io.File
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

class VelocitySectorsPlugin @Inject constructor(
    @DataDirectory private val dataDirectory: Path,
) {
    private var client: BackendClient? = null

    @Subscribe
    fun onProxyInitialize(event: ProxyInitializeEvent) {
        val config = ConfigManager(dataDirectory.toFile()).register<ProxyConfig>("config.yml")

        val packets = PacketTypes(SectorsProtocol.packetTypes)
        val backend = BackendClient(
            settings = config.server.toBackendClientSettings(dataDirectory),
            packets = packets,
            handlers = PacketHandlers.Builder(packets).build(),
            registration = ProxyRegisterRequest,
        )
        backend.start()
        client = backend
    }

    @Subscribe
    fun onProxyShutdown(event: ProxyShutdownEvent): EventTask =
        EventTask.resumeWhenComplete(client?.close() ?: CompletableFuture.completedFuture<Void>(null))
}
