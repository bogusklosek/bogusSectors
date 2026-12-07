package dev.klosek.sectors.backend.infra.api.controller

import dev.klosek.sectors.backend.application.players.result.PlayerJoin
import dev.klosek.sectors.backend.application.players.usecase.FindPlayerUseCase
import dev.klosek.sectors.backend.application.players.usecase.JoinPlayerUseCase
import dev.klosek.sectors.backend.application.players.usecase.RoutePlayerUseCase
import dev.klosek.sectors.backend.application.players.usecase.SavePlayerStateUseCase
import dev.klosek.sectors.backend.application.players.usecase.TransferPlayerUseCase
import dev.klosek.sectors.backend.infra.api.packet.ConnectionGateway
import dev.klosek.sectors.backend.infra.api.packet.PacketController
import dev.klosek.sectors.backend.infra.api.packet.PacketHandler
import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.sector.PlayerFindByIdRequest
import dev.klosek.sectors.common.sector.PlayerFindByNameRequest
import dev.klosek.sectors.common.sector.PlayerFindResponse
import dev.klosek.sectors.common.sector.PlayerJoinRequest
import dev.klosek.sectors.common.sector.PlayerJoinResponse
import dev.klosek.sectors.common.sector.PlayerRouteRequest
import dev.klosek.sectors.common.sector.PlayerRouteResponse
import dev.klosek.sectors.common.sector.PlayerStateSaveRequest
import dev.klosek.sectors.common.sector.PlayerStateSaveResponse
import dev.klosek.sectors.common.transfer.PlayerTransferRequest
import dev.klosek.sectors.common.transfer.PlayerTransferResponse
import dev.klosek.sectors.common.transfer.TransferEntities
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

// Route, join, save and transfer block on MongoDB, so they run on persistenceExecutor instead of the 4 packet handler threads.
@PacketController
class PlayerController(
    private val routePlayer: RoutePlayerUseCase,
    private val joinPlayer: JoinPlayerUseCase,
    private val savePlayerState: SavePlayerStateUseCase,
    private val transferPlayer: TransferPlayerUseCase,
    private val findPlayer: FindPlayerUseCase,
    private val persistenceExecutor: Executor,
) {
    @PacketHandler
    fun route(request: PlayerRouteRequest): CompletableFuture<PlayerRouteResponse> =
        CompletableFuture.supplyAsync({ PlayerRouteResponse(sector = routePlayer(request.uuid)?.value) }, persistenceExecutor)

    @PacketHandler
    fun join(request: PlayerJoinRequest, connection: Connection): CompletableFuture<PlayerJoinResponse> =
        CompletableFuture.supplyAsync({
            when (val joined = joinPlayer(gateway = ConnectionGateway(connection), playerId = request.uuid)) {
                is PlayerJoin.Accepted -> PlayerJoinResponse(
                    accepted = true,
                    state = joined.state,
                    targetLocation = joined.transfer?.targetLocation,
                    transferCooldownMillis = joined.transferCooldown.toMillis(),
                    arrival = joined.transfer?.cause,
                    entities = joined.transfer?.entities ?: TransferEntities(),
                    fromSector = joined.transfer?.source?.value,
                    arrivalAction = joined.transfer?.arrivalAction,
                )
                PlayerJoin.Refused -> PlayerJoinResponse(accepted = false)
            }
        }, persistenceExecutor)

    @PacketHandler
    fun save(request: PlayerStateSaveRequest, connection: Connection): CompletableFuture<PlayerStateSaveResponse> =
        CompletableFuture.supplyAsync({
            PlayerStateSaveResponse(saved = savePlayerState(gateway = ConnectionGateway(connection), state = request.state))
        }, persistenceExecutor)

    @PacketHandler
    fun transfer(request: PlayerTransferRequest, connection: Connection): CompletableFuture<PlayerTransferResponse> =
        CompletableFuture.supplyAsync({
            transferPlayer(
                gateway = ConnectionGateway(connection),
                playerId = request.uuid,
                fromLocation = request.fromLocation,
                toLocation = request.toLocation,
                state = request.state,
                cause = request.cause,
                entities = request.entities,
                targetWorld = request.targetWorld,
                arrivalAction = request.arrivalAction,
            )
        }, persistenceExecutor)
            .thenCompose { pending -> pending }
            .thenApply { result -> PlayerTransferResponse(result = result) }

    @PacketHandler
    fun findById(request: PlayerFindByIdRequest): CompletableFuture<PlayerFindResponse> = findPlayer(request)

    @PacketHandler
    fun findByName(request: PlayerFindByNameRequest): CompletableFuture<PlayerFindResponse> = findPlayer(request)
}
