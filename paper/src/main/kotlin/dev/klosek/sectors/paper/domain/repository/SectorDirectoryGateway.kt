package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.sector.SectorInfo
import java.util.concurrent.CompletableFuture

interface SectorDirectoryGateway {

    fun activeSectors(): CompletableFuture<List<SectorInfo>>
}
