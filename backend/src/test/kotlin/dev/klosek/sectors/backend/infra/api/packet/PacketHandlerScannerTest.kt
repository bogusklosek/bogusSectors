package dev.klosek.sectors.backend.infra.api.packet

import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.RequestType
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterResponse
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture

class PacketHandlerScannerTest {
    private val packets = PacketTypes(
        listOf(
            RequestType.of<SectorRegisterRequest, SectorRegisterResponse>(),
            RequestType.of<SectorListRequest, SectorListResponse>(),
            MessageType.of<SectorHeartbeat>(),
        ),
    )

    @Test
    fun `a controller with request and message handlers of every parameter shape builds`() {
        assertThat(scan(ValidController())).isNotNull()
        assertThat(scan(OtherShapesController())).isNotNull()
    }

    @Test
    fun `a non-public handler is rejected`() {
        assertRejected(PrivateHandlerController(), "list")
    }

    @Test
    fun `a suspend handler is rejected`() {
        assertRejected(SuspendHandlerController(), "list")
    }

    @Test
    fun `a handler without a packet parameter is rejected`() {
        assertRejected(NoParameterController(), "list")
    }

    @Test
    fun `a second parameter other than Connection is rejected`() {
        assertRejected(WrongSecondParameterController(), "list")
    }

    @Test
    fun `a packet type outside the catalog is rejected`() {
        assertRejected(UncataloguedPacketController(), "proxy")
    }

    @Test
    fun `a request handler returning another response type is rejected`() {
        assertRejected(WrongResponseController(), "list")
    }

    @Test
    fun `a request handler returning a future of another response type is rejected`() {
        assertRejected(WrongFutureController(), "list")
    }

    @Test
    fun `a message handler that returns a value is rejected`() {
        assertRejected(ValuedMessageController(), "heartbeat")
    }

    @Test
    fun `a packet handled by two controllers is rejected naming both methods`() {
        val first = FirstListController()
        val second = SecondListController()

        assertThatThrownBy { scan(first, second) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("${second.javaClass.name}.list")
            .hasMessageContaining("${first.javaClass.name}.list")
    }

    private fun scan(vararg controllers: Any): PacketHandlers = PacketHandlerScanner(packets).scan(controllers.asList())

    private fun assertRejected(controller: Any, method: String) {
        assertThatThrownBy { scan(controller) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("${controller.javaClass.name}.$method")
    }

    class ValidController {
        @PacketHandler
        fun list(request: SectorListRequest): SectorListResponse = SectorListResponse(sectors = emptyList())

        @PacketHandler
        fun register(request: SectorRegisterRequest, connection: Connection): CompletableFuture<SectorRegisterResponse> =
            CompletableFuture.completedFuture(SectorRegisterResponse(accepted = true))

        @PacketHandler
        fun heartbeat(message: SectorHeartbeat, connection: Connection) {}
    }

    class OtherShapesController {
        @PacketHandler
        fun list(request: SectorListRequest): CompletableFuture<SectorListResponse> =
            CompletableFuture.completedFuture(SectorListResponse(sectors = emptyList()))

        @PacketHandler
        fun register(request: SectorRegisterRequest, connection: Connection): SectorRegisterResponse =
            SectorRegisterResponse(accepted = true)

        @PacketHandler
        fun heartbeat(message: SectorHeartbeat) {}
    }

    class PrivateHandlerController {
        @PacketHandler
        private fun list(request: SectorListRequest): SectorListResponse = SectorListResponse(sectors = emptyList())
    }

    class SuspendHandlerController {
        @PacketHandler
        suspend fun list(request: SectorListRequest): SectorListResponse = SectorListResponse(sectors = emptyList())
    }

    class NoParameterController {
        @PacketHandler
        fun list(): SectorListResponse = SectorListResponse(sectors = emptyList())
    }

    class WrongSecondParameterController {
        @PacketHandler
        fun list(request: SectorListRequest, text: String): SectorListResponse = SectorListResponse(sectors = emptyList())
    }

    class UncataloguedPacketController {
        @PacketHandler
        fun proxy(request: ProxyRegisterRequest): ProxyRegisterResponse = ProxyRegisterResponse(accepted = true)
    }

    class WrongResponseController {
        @PacketHandler
        fun list(request: SectorListRequest): SectorRegisterResponse = SectorRegisterResponse(accepted = true)
    }

    class WrongFutureController {
        @PacketHandler
        fun list(request: SectorListRequest): CompletableFuture<SectorRegisterResponse> =
            CompletableFuture.completedFuture(SectorRegisterResponse(accepted = true))
    }

    class ValuedMessageController {
        @PacketHandler
        fun heartbeat(message: SectorHeartbeat): Boolean = true
    }

    class FirstListController {
        @PacketHandler
        fun list(request: SectorListRequest): SectorListResponse = SectorListResponse(sectors = emptyList())
    }

    class SecondListController {
        @PacketHandler
        fun list(request: SectorListRequest): SectorListResponse = SectorListResponse(sectors = emptyList())
    }
}
