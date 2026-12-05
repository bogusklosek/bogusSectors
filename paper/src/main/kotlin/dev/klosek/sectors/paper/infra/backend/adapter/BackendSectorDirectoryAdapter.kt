package dev.klosek.sectors.paper.infra.backend.adapter

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.paper.domain.repository.SectorDirectoryGateway
import java.util.concurrent.CompletableFuture

class BackendSectorDirectoryAdapter(
    private val client: BackendClient,
) : SectorDirectoryGateway {

    override fun activeSectors(): CompletableFuture<List<SectorInfo>> =
        client.request(SectorListRequest).thenApply { it.sectors }
}
