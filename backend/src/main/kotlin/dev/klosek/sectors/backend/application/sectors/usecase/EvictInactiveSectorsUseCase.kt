package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import org.slf4j.LoggerFactory
import java.time.Duration

class EvictInactiveSectorsUseCase(
    private val sectors: SectorRepository,
    private val inactiveTimeout: Duration,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    private val log = LoggerFactory.getLogger(EvictInactiveSectorsUseCase::class.java)

    init {
        require(inactiveTimeout.isPositive) { "inactiveTimeout must be positive, was $inactiveTimeout" }
    }

    operator fun invoke(): List<SectorDescriptor> {
        val now = nanoTime()
        val inactive = mutableListOf<SectorDescriptor>()
        for (sector in sectors.findAll()) {
            if (!sector.isStaleAt(nowNanos = now, timeout = inactiveTimeout)) continue
            // A heartbeat that landed since the read wins: the swap then fails.
            if (!sectors.replace(expected = sector, updated = sector.deactivate())) continue
            log.info("sector {} marked inactive", sector.descriptor.id.value)
            inactive += sector.descriptor
        }
        return inactive
    }
}
