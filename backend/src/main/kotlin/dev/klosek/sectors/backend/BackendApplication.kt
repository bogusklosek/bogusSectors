package dev.klosek.sectors.backend;

import dev.klosek.sectors.backend.application.chat.usecase.RelayChatMessageUseCase
import dev.klosek.sectors.backend.application.players.service.PlayerLocks
import dev.klosek.sectors.backend.application.players.service.TransferCooldowns
import dev.klosek.sectors.backend.application.players.usecase.FindPlayerUseCase
import dev.klosek.sectors.backend.application.players.usecase.JoinPlayerUseCase
import dev.klosek.sectors.backend.application.players.usecase.RemoveExpiredTransfersUseCase
import dev.klosek.sectors.backend.application.players.usecase.RoutePlayerUseCase
import dev.klosek.sectors.backend.application.players.usecase.SavePlayerStateUseCase
import dev.klosek.sectors.backend.application.players.usecase.TransferPlayerUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.EvictInactiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.ListActiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RecordSectorHeartbeatUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RelayChannelMessageUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RegisterProxyUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RegisterSectorUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.UnregisterClientUseCase
import dev.klosek.sectors.backend.domain.repository.ProxyRepository
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.domain.repository.StateRepository
import dev.klosek.sectors.backend.domain.repository.TransferRepository
import dev.klosek.sectors.backend.domain.service.PortalDestinationResolver
import dev.klosek.sectors.backend.domain.service.SpawnSectorSelector
import dev.klosek.sectors.backend.domain.service.TransferDestinationResolver
import dev.klosek.sectors.backend.infra.config.PacketServerProperties
import dev.klosek.sectors.backend.infra.persistence.adapter.ProxyRepositoryImpl
import dev.klosek.sectors.backend.infra.persistence.adapter.SectorRepositoryImpl
import dev.klosek.sectors.backend.infra.persistence.adapter.StateRepositoryImpl
import dev.klosek.sectors.backend.infra.persistence.adapter.TransferRepositoryImpl
import dev.klosek.sectors.backend.infra.persistence.repository.StateMongoRepository
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@SpringBootApplication
class BackendApplication {
    @Bean
    fun sectorRepository(): SectorRepository = SectorRepositoryImpl()

    @Bean
    fun proxyRepository(): ProxyRepository = ProxyRepositoryImpl()

    @Bean
    fun transferRepository(): TransferRepository = TransferRepositoryImpl()

    @Bean
    fun stateRepository(mongo: StateMongoRepository): StateRepository = StateRepositoryImpl(mongo)

    @Bean
    fun registerSectorUseCase(sectors: SectorRepository): RegisterSectorUseCase = RegisterSectorUseCase(sectors)

    @Bean
    fun recordSectorHeartbeatUseCase(sectors: SectorRepository): RecordSectorHeartbeatUseCase = RecordSectorHeartbeatUseCase(sectors)

    @Bean
    fun relayChannelMessageUseCase(sectors: SectorRepository): RelayChannelMessageUseCase = RelayChannelMessageUseCase(sectors)

    @Bean
    fun relayChatMessageUseCase(sectors: SectorRepository): RelayChatMessageUseCase = RelayChatMessageUseCase(sectors)

    @Bean
    fun listActiveSectorsUseCase(sectors: SectorRepository): ListActiveSectorsUseCase = ListActiveSectorsUseCase(sectors)

    @Bean
    fun evictInactiveSectorsUseCase(
        sectors: SectorRepository,
        properties: PacketServerProperties,
    ): EvictInactiveSectorsUseCase = EvictInactiveSectorsUseCase(sectors = sectors, inactiveTimeout = properties.inactiveTimeout)

    @Bean
    fun registerProxyUseCase(proxies: ProxyRepository): RegisterProxyUseCase = RegisterProxyUseCase(proxies)

    @Bean
    fun unregisterClientUseCase(sectors: SectorRepository, proxies: ProxyRepository): UnregisterClientUseCase =
        UnregisterClientUseCase(sectors = sectors, proxies = proxies)

    @Bean
    fun findPlayerUseCase(proxies: ProxyRepository): FindPlayerUseCase = FindPlayerUseCase(proxies)

    @Bean
    fun playerLocks(): PlayerLocks = PlayerLocks()

    @Bean
    fun transferCooldowns(properties: PacketServerProperties): TransferCooldowns = TransferCooldowns(properties.transferCooldown)

    @Bean
    fun spawnSectorSelector(sectors: SectorRepository): SpawnSectorSelector = SpawnSectorSelector(sectors)

    @Bean
    fun transferDestinationResolver(sectors: SectorRepository): TransferDestinationResolver = TransferDestinationResolver(sectors)

    @Bean
    fun portalDestinationResolver(sectors: SectorRepository, spawnSelector: SpawnSectorSelector): PortalDestinationResolver =
        PortalDestinationResolver(sectors = sectors, spawns = spawnSelector)

    @Bean
    fun routePlayerUseCase(
        sectors: SectorRepository,
        states: StateRepository,
        transfers: TransferRepository,
        spawnSelector: SpawnSectorSelector,
        properties: PacketServerProperties,
    ): RoutePlayerUseCase =
        RoutePlayerUseCase(
            sectors = sectors,
            states = states,
            transfers = transfers,
            spawnSelector = spawnSelector,
            transferTimeout = properties.transferTimeout,
        )

    @Bean
    fun joinPlayerUseCase(
        sectors: SectorRepository,
        states: StateRepository,
        transfers: TransferRepository,
        locks: PlayerLocks,
        cooldowns: TransferCooldowns,
        properties: PacketServerProperties,
    ): JoinPlayerUseCase =
        JoinPlayerUseCase(
            sectors = sectors,
            states = states,
            transfers = transfers,
            locks = locks,
            cooldowns = cooldowns,
            transferTimeout = properties.transferTimeout,
        )

    @Bean
    fun savePlayerStateUseCase(
        sectors: SectorRepository,
        states: StateRepository,
        locks: PlayerLocks,
    ): SavePlayerStateUseCase = SavePlayerStateUseCase(sectors = sectors, states = states, locks = locks)

    @Bean
    fun removeExpiredTransfersUseCase(
        transfers: TransferRepository,
        properties: PacketServerProperties,
    ): RemoveExpiredTransfersUseCase =
        RemoveExpiredTransfersUseCase(transfers = transfers, transferTimeout = properties.transferTimeout)

    @Bean
    fun transferPlayerUseCase(
        sectors: SectorRepository,
        destinations: TransferDestinationResolver,
        portals: PortalDestinationResolver,
        states: StateRepository,
        transfers: TransferRepository,
        proxies: ProxyRepository,
        locks: PlayerLocks,
        cooldowns: TransferCooldowns,
        properties: PacketServerProperties,
        persistenceExecutor: ExecutorService,
    ): TransferPlayerUseCase =
        TransferPlayerUseCase(
            sectors = sectors,
            destinations = destinations,
            portals = portals,
            states = states,
            transfers = transfers,
            proxies = proxies,
            locks = locks,
            cooldowns = cooldowns,
            transferTimeout = properties.transferTimeout,
            executor = persistenceExecutor,
        )

    @Bean(destroyMethod = "close")
    fun persistenceExecutor(): ExecutorService = Executors.newVirtualThreadPerTaskExecutor()
}

fun main(args: Array<String>) {
    runApplication<BackendApplication>(*args)
}
