package dev.klosek.sectors.backend;

import dev.klosek.sectors.backend.application.sectors.usecase.EvictInactiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.ListActiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RecordSectorHeartbeatUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RegisterProxyUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RegisterSectorUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.UnregisterClientUseCase
import dev.klosek.sectors.backend.domain.repository.ProxyRepository
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.backend.infra.config.PacketServerProperties
import dev.klosek.sectors.backend.infra.persistence.adapter.ProxyRepositoryImpl
import dev.klosek.sectors.backend.infra.persistence.adapter.SectorRepositoryImpl
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean

@SpringBootApplication
class BackendApplication {
    @Bean
    fun sectorRepository(): SectorRepository = SectorRepositoryImpl()

    @Bean
    fun proxyRepository(): ProxyRepository = ProxyRepositoryImpl()

    @Bean
    fun registerSectorUseCase(sectors: SectorRepository): RegisterSectorUseCase = RegisterSectorUseCase(sectors)

    @Bean
    fun recordSectorHeartbeatUseCase(sectors: SectorRepository): RecordSectorHeartbeatUseCase = RecordSectorHeartbeatUseCase(sectors)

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
}

fun main(args: Array<String>) {
    runApplication<BackendApplication>(*args)
}
