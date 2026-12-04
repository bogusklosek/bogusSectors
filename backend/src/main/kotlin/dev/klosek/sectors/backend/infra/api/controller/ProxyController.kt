package dev.klosek.sectors.backend.infra.api.controller

import dev.klosek.sectors.backend.application.sectors.usecase.RegisterProxyUseCase
import dev.klosek.sectors.backend.infra.api.packet.ConnectionGateway
import dev.klosek.sectors.backend.infra.api.packet.PacketController
import dev.klosek.sectors.backend.infra.api.packet.PacketHandler
import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse

@PacketController
class ProxyController(
    private val registerProxy: RegisterProxyUseCase,
) {
    @PacketHandler
    fun register(request: ProxyRegisterRequest, connection: Connection): ProxyRegisterResponse =
        ProxyRegisterResponse(accepted = registerProxy(ConnectionGateway(connection)))
}
