package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.domain.repository.ProxyRepository
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.sector.PlayerFindResponse
import java.util.concurrent.CompletableFuture

class FindPlayerUseCase(
    private val proxies: ProxyRepository,
) {
    /** Passes [request] on to the proxy, the one place that knows the server of every online player. */
    operator fun invoke(request: Request<PlayerFindResponse>): CompletableFuture<PlayerFindResponse> {
        val proxy = checkNotNull(proxies.find()) { "no proxy is connected" }
        return proxy.request(request)
    }
}
