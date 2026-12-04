package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.ActiveSector
import dev.klosek.sectors.backend.domain.repository.SectorRepository

class ListActiveSectorsUseCase(
    private val sectors: SectorRepository,
) {
    operator fun invoke(): List<ActiveSector> = sectors.findAll().mapNotNull { sector -> sector.toActiveSector() }
}
