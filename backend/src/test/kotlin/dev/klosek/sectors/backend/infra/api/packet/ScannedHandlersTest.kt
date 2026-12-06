package dev.klosek.sectors.backend.infra.api.packet

import dev.klosek.sectors.backend.infra.api.packet.ScannedHandlersTest.Received
import dev.klosek.sectors.common.SectorsProtocol
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.BackendClientSettings
import dev.klosek.sectors.common.connection.ClientState
import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.connection.ConnectionListener
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.connection.PacketServer
import dev.klosek.sectors.common.connection.PacketServerSettings
import dev.klosek.sectors.common.connection.RemoteException
import dev.klosek.sectors.common.connection.TestCertificates
import dev.klosek.sectors.common.connection.TransportType
import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterResponse
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import io.netty.handler.ssl.SslProvider
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TIMEOUT_SECONDS = 5L
private const val MAX_FRAME_BYTES = 1_048_576

private val LIST_RESPONSE = SectorListResponse(
    sectors = listOf(
        SectorInfo(
            id = "spawn",
            name = "spawn",
            type = SectorType.WORLD,
            world = WorldType.OVERWORLD,
            bounds = SectorBounds(minX = 0, minZ = 0, maxX = 100, maxZ = 100),
            spawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
            status = SectorStatus.ONLINE,
            onlinePlayers = 3,
            maxPlayers = 50,
            mspt = 19.5,
        ),
    ),
)

class ScannedHandlersTest {
    @TempDir
    lateinit var directory: Path

    private val certificates: TestCertificates by lazy { TestCertificates.generate(directory) }
    private val packets = PacketTypes(SectorsProtocol.packetTypes)
    private val servers = mutableListOf<PacketServer>()
    private val clients = mutableListOf<BackendClient>()

    @AfterEach
    fun closeEverything() {
        clients.forEach { it.close().get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        servers.forEach { it.close().get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
    }

    @Test
    fun `a synchronous result reaches the client`() {
        val client = connect(SyncListController())

        assertThat(client.request(SectorListRequest).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo(LIST_RESPONSE)
    }

    @Test
    fun `a CompletableFuture result reaches the client`() {
        val client = connect(FutureListController())

        assertThat(client.request(SectorListRequest).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo(LIST_RESPONSE)
    }

    @Test
    fun `a handler that throws fails the request with HANDLER_FAILED`() {
        val client = connect(ThrowingListController())

        assertHandlerFailed(client.request(SectorListRequest))
    }

    @Test
    fun `a handler that returns a failed future fails the request with HANDLER_FAILED`() {
        val client = connect(FailedFutureListController())

        assertHandlerFailed(client.request(SectorListRequest))
    }

    @Test
    fun `a message reaches a (message, Connection) handler with its payload and an open connection`() {
        val received = LinkedBlockingQueue<Received>()
        val client = connect(HeartbeatController(received))
        val sent = SectorHeartbeat(onlinePlayers = 7, mspt = 20.0)

        assertThat(client.send(sent)).isTrue()

        val delivery = checkNotNull(received.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "the heartbeat was not delivered" }
        assertThat(delivery).isEqualTo(Received(message = sent, connectionOpen = true))
    }

    private fun connect(vararg controllers: Any): BackendClient {
        val handlers = PacketHandlerScanner(packets).scan(listOf(RegistrationController(), *controllers))
        val server = PacketServer(
            settings = serverSettings(),
            packets = packets,
            handlers = handlers,
            listener = ConnectionListener { },
        )
        servers += server
        server.start().get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        val client = BackendClient(
            settings = clientSettings(port = server.port),
            packets = packets,
            handlers = PacketHandlers.Builder(packets).build(),
            registration = sectorRegistration(),
        )
        clients += client
        client.start()
        eventually("the client to register") { client.state == ClientState.REGISTERED }
        return client
    }

    private fun assertHandlerFailed(future: CompletableFuture<SectorListResponse>) {
        assertThatThrownBy { future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
            .isInstanceOf(ExecutionException::class.java)
            .hasCauseInstanceOf(RemoteException::class.java)
            .cause()
            .extracting("code")
            .isEqualTo(ErrorCode.HANDLER_FAILED)
    }

    private fun serverSettings(): PacketServerSettings =
        PacketServerSettings(
            bindAddress = "127.0.0.1",
            port = 0,
            tls = certificates.server,
            sslProvider = SslProvider.JDK,
            transport = TransportType.NIO,
            maxFrameBytes = MAX_FRAME_BYTES,
            handshakeTimeout = 5.seconds,
            registrationTimeout = 5.seconds,
            readIdleTimeout = 5.seconds,
            requestTimeout = 5.seconds,
            ioThreads = 1,
            handlerThreads = 2,
            handlerQueueCapacity = 64,
        )

    private fun clientSettings(port: Int): BackendClientSettings =
        BackendClientSettings(
            host = "127.0.0.1",
            port = port,
            tls = certificates.client,
            sslProvider = SslProvider.JDK,
            transport = TransportType.NIO,
            maxFrameBytes = MAX_FRAME_BYTES,
            connectTimeout = 2.seconds,
            handshakeTimeout = 5.seconds,
            requestTimeout = 5.seconds,
            pingInterval = 1.seconds,
            readIdleTimeout = 5.seconds,
            reconnectMinDelay = 100.milliseconds,
            reconnectMaxDelay = 1.seconds,
            handlerThreads = 1,
        )

    private fun sectorRegistration(): SectorRegisterRequest =
        SectorRegisterRequest(
            id = "spawn",
            name = "spawn",
            type = SectorType.WORLD,
            world = WorldType.OVERWORLD,
            bounds = SectorBounds(minX = 0, minZ = 0, maxX = 100, maxZ = 100),
            borderTriggerDistance = 3.0,
            spawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
            maxPlayers = 50,
        )

    private fun eventually(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TIMEOUT_SECONDS.seconds.inWholeNanoseconds
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    data class Received(val message: SectorHeartbeat, val connectionOpen: Boolean)

    class RegistrationController {
        @PacketHandler
        fun register(request: SectorRegisterRequest, connection: Connection): SectorRegisterResponse =
            SectorRegisterResponse(accepted = true)
    }

    class SyncListController {
        @PacketHandler
        fun list(request: SectorListRequest): SectorListResponse = LIST_RESPONSE
    }

    class FutureListController {
        @PacketHandler
        fun list(request: SectorListRequest): CompletableFuture<SectorListResponse> =
            CompletableFuture.completedFuture(LIST_RESPONSE)
    }

    class ThrowingListController {
        @PacketHandler
        fun list(request: SectorListRequest): SectorListResponse = throw IllegalStateException("boom on purpose")
    }

    class FailedFutureListController {
        @PacketHandler
        fun list(request: SectorListRequest): CompletableFuture<SectorListResponse> =
            CompletableFuture.failedFuture(IllegalStateException("boom on purpose"))
    }

    class HeartbeatController(private val received: LinkedBlockingQueue<Received>) {
        @PacketHandler
        fun heartbeat(message: SectorHeartbeat, connection: Connection) {
            received.add(Received(message = message, connectionOpen = connection.isOpen))
        }
    }
}
