package dev.klosek.sectors.backend.infra.config

import dev.klosek.sectors.backend.application.players.usecase.RemoveExpiredTransfersUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.EvictInactiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.UnregisterClientUseCase
import dev.klosek.sectors.backend.infra.api.packet.ConnectionGateway
import dev.klosek.sectors.backend.infra.api.packet.PacketController
import dev.klosek.sectors.backend.infra.api.packet.PacketHandlerScanner
import dev.klosek.sectors.backend.infra.scheduler.EvictionScheduler
import dev.klosek.sectors.common.SectorsProtocol
import dev.klosek.sectors.common.connection.ConnectionListener
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.connection.PacketServer
import dev.klosek.sectors.common.connection.PacketServerSettings
import dev.klosek.sectors.common.protocol.PacketTypes
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
@EnableConfigurationProperties(PacketServerProperties::class)
class PacketServerConfiguration {
    @Bean
    fun packetTypes(): PacketTypes = PacketTypes(SectorsProtocol.packetTypes)

    @Bean
    fun packetHandlers(packets: PacketTypes, context: ApplicationContext): PacketHandlers =
        PacketHandlerScanner(packets).scan(context.getBeansWithAnnotation(PacketController::class.java).values)

    @Bean
    fun connectionListener(unregisterClient: UnregisterClientUseCase): ConnectionListener =
        ConnectionListener { connection -> unregisterClient(ConnectionGateway(connection)) }

    @Bean
    fun packetServer(
        properties: PacketServerProperties,
        packets: PacketTypes,
        handlers: PacketHandlers,
        listener: ConnectionListener,
    ): PacketServer =
        PacketServer(
            settings = properties.toSettings(),
            packets = packets,
            handlers = handlers,
            listener = listener,
        )

    @Bean
    fun packetServerLifecycle(server: PacketServer): PacketServerLifecycle = PacketServerLifecycle(server)

    @Bean(initMethod = "start")
    fun evictionScheduler(
        evictInactiveSectors: EvictInactiveSectorsUseCase,
        removeExpiredTransfers: RemoveExpiredTransfersUseCase,
        properties: PacketServerProperties,
    ): EvictionScheduler =
        EvictionScheduler(
            evictInactiveSectors = evictInactiveSectors,
            removeExpiredTransfers = removeExpiredTransfers,
            interval = properties.evictionInterval,
        )
}
