package dev.klosek.sectors.velocity.infra.velocity.adapter

import com.velocitypowered.api.proxy.ConnectionRequestBuilder
import com.velocitypowered.api.proxy.ProxyServer
import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.connection.RequestHandler
import dev.klosek.sectors.common.transfer.ProxyMovePlayerRequest
import dev.klosek.sectors.common.transfer.ProxyMovePlayerResponse
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import java.util.concurrent.CompletableFuture

class ProxyMovePlayerHandler(private val proxy: ProxyServer) :
    RequestHandler<ProxyMovePlayerRequest, ProxyMovePlayerResponse> {

    override fun handle(
        request: ProxyMovePlayerRequest,
        connection: Connection,
    ): CompletableFuture<ProxyMovePlayerResponse> {
        val player = proxy.getPlayer(request.uuid).orElse(null)
            ?: return refused(TransferRefusedReason.PLAYER_OFFLINE)
        val server = proxy.getServer(request.sector).orElse(null)
            ?: return refused(TransferRefusedReason.UNKNOWN_SECTOR)
        if (player.currentServer.map { it.server }.orElse(null) == server) {
            return refused(TransferRefusedReason.ALREADY_IN_SECTOR)
        }
        return player.createConnectionRequest(server).connect().handle { result, failure ->
            val reason = if (failure == null) refusedReasonOf(result.status) else TransferRefusedReason.SECTOR_OFFLINE
            ProxyMovePlayerResponse(refusedReason = reason)
        }
    }

    private fun refusedReasonOf(status: ConnectionRequestBuilder.Status): TransferRefusedReason? =
        when (status) {
            ConnectionRequestBuilder.Status.SUCCESS -> null
            ConnectionRequestBuilder.Status.ALREADY_CONNECTED -> TransferRefusedReason.ALREADY_IN_SECTOR
            ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS -> TransferRefusedReason.ALREADY_TRANSFERRING
            ConnectionRequestBuilder.Status.CONNECTION_CANCELLED,
            ConnectionRequestBuilder.Status.SERVER_DISCONNECTED,
            -> TransferRefusedReason.SECTOR_OFFLINE
        }

    private fun refused(reason: TransferRefusedReason): CompletableFuture<ProxyMovePlayerResponse> =
        CompletableFuture.completedFuture(ProxyMovePlayerResponse(refusedReason = reason))
}
