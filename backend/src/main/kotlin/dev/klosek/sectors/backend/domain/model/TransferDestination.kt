package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.common.transfer.SectorLocation

data class TransferDestination(val sector: RegisteredSector, val location: SectorLocation)
