package dev.klosek.sectors.backend.infra.api

import dev.klosek.sectors.backend.application.sectors.usecase.ListActiveSectorsUseCase
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.SectorsProtocol
import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.BackendClientSettings
import dev.klosek.sectors.common.connection.ClientState
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.connection.PacketServer
import dev.klosek.sectors.common.connection.TestCertificates
import dev.klosek.sectors.common.connection.TransportType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.RegistrationResponse
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import io.netty.handler.ssl.SslProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TIMEOUT_SECONDS = 5L

@SpringBootTest(properties = ["sectors.server.port=0", "sectors.server.inactive-timeout=1s"])
class PacketApiIntegrationTest {
    @Autowired
    private lateinit var server: PacketServer

    @Autowired
    private lateinit var listActiveSectors: ListActiveSectorsUseCase

    @Autowired
    private lateinit var sectors: SectorRepository

    private val packets = PacketTypes(SectorsProtocol.packetTypes)
    private val clients = mutableListOf<BackendClient>()

    @AfterEach
    fun closeClients() {
        clients.forEach { it.close().get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        clients.clear()
        eventually("the server to forget the closed clients") { listActiveSectors().isEmpty() }
    }

    @Test
    fun `a heartbeat from a registered sector is listed to a proxy`() {
        val proxy = connect(ProxyRegisterRequest)
        val sector = connect(sectorRegistration("spawn"))

        assertThat(sector.send(SectorHeartbeat(onlinePlayers = 3, mspt = 20.0))).isTrue()

        eventually("the sector to be listed") { listed(proxy).isNotEmpty() }
        assertThat(listed(proxy).map { it.id to it.onlinePlayers }).containsExactly("spawn" to 3)
    }

    @Test
    fun `a second session with the same sector id replaces the first`() {
        val proxy = connect(ProxyRegisterRequest)
        val first = connect(sectorRegistration("spawn"))
        first.send(SectorHeartbeat(onlinePlayers = 1, mspt = 20.0))
        eventually("the first session to be listed") { listed(proxy).isNotEmpty() }

        val second = connect(sectorRegistration("spawn"))
        eventually("the first session to be closed by GOAWAY") { first.state == ClientState.CLOSED }
        second.send(SectorHeartbeat(onlinePlayers = 2, mspt = 20.0))

        eventually("the second session to be listed") { listed(proxy).isNotEmpty() }
        assertThat(listed(proxy).map { it.id to it.onlinePlayers }).containsExactly("spawn" to 2)
    }

    @Test
    fun `a sector whose connection closes leaves the list`() {
        val proxy = connect(ProxyRegisterRequest)
        val sector = connect(sectorRegistration("spawn"))
        sector.send(SectorHeartbeat(onlinePlayers = 1, mspt = 20.0))
        eventually("the sector to be listed") { listed(proxy).isNotEmpty() }

        sector.close().get(TIMEOUT_SECONDS, TimeUnit.SECONDS)

        eventually("the closed sector to leave the list") { listed(proxy).isEmpty() }
    }

    @Test
    fun `a sector without heartbeats is evicted from the list`() {
        val proxy = connect(ProxyRegisterRequest)
        val sector = connect(sectorRegistration("spawn"))
        sector.send(SectorHeartbeat(onlinePlayers = 1, mspt = 20.0))
        eventually("the sector to be listed") { listed(proxy).isNotEmpty() }

        eventually("the silent sector to be evicted", timeout = 10.seconds) { listed(proxy).isEmpty() }
    }

    @Test
    fun `the backend reaches a registered sector through its domain gateway`() {
        val heartbeats = CompletableFuture<SectorHeartbeat>()
        val handlers = PacketHandlers.Builder(packets)
            .onRequest(SectorListRequest::class) { _, _ ->
                CompletableFuture.completedFuture(SectorListResponse(sectors = emptyList()))
            }
            .onMessage(SectorHeartbeat::class) { heartbeat, _ -> heartbeats.complete(heartbeat) }
            .build()
        connect(sectorRegistration("spawn"), handlers)
        val gateway = sectors.findById(SectorId("spawn"))?.gateway ?: error("the sector is not in the domain")

        assertThat(gateway.request(SectorListRequest).get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            .isEqualTo(SectorListResponse(sectors = emptyList()))
        assertThat(gateway.send(SectorHeartbeat(onlinePlayers = 4, mspt = 20.0))).isTrue()
        assertThat(heartbeats.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).onlinePlayers).isEqualTo(4)
    }

    @Test
    fun `a sector the backend cannot use is refused and not retried`() {
        val client = BackendClient(
            settings = clientSettings(),
            packets = packets,
            handlers = PacketHandlers.Builder(packets).build(),
            registration = sectorRegistration("spawn").copy(type = SectorType.SPAWN, world = WorldType.NETHER),
        )
        clients += client

        client.start()

        eventually("the client to stop after the refusal") { client.state == ClientState.CLOSED }
        assertThat(client.reconnects).isZero()
    }

    private fun connect(
        registration: Request<out RegistrationResponse>,
        handlers: PacketHandlers = PacketHandlers.Builder(packets).build(),
    ): BackendClient {
        val client = BackendClient(
            settings = clientSettings(),
            packets = packets,
            handlers = handlers,
            registration = registration,
        )
        clients += client
        client.start()
        eventually("the client to register") { client.state == ClientState.REGISTERED }
        return client
    }

    private fun listed(proxy: BackendClient): List<SectorInfo> =
        proxy.request(SectorListRequest).get(TIMEOUT_SECONDS, TimeUnit.SECONDS).sectors

    private fun clientSettings(): BackendClientSettings =
        BackendClientSettings(
            host = "127.0.0.1",
            port = server.port,
            tls = certificates.client,
            sslProvider = SslProvider.JDK,
            transport = TransportType.NIO,
            maxFrameBytes = 1_048_576,
            connectTimeout = 2.seconds,
            handshakeTimeout = 5.seconds,
            requestTimeout = 5.seconds,
            pingInterval = 1.seconds,
            readIdleTimeout = 5.seconds,
            reconnectMinDelay = 100.milliseconds,
            reconnectMaxDelay = 1.seconds,
            handlerThreads = 1,
        )

    private fun sectorRegistration(id: String): SectorRegisterRequest =
        SectorRegisterRequest(
            id = id,
            name = id,
            type = SectorType.WORLD,
            world = WorldType.OVERWORLD,
            bounds = SectorBounds(minX = 0, minZ = 0, maxX = 100, maxZ = 100),
            borderTriggerDistance = 3.0,
            spawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
            maxPlayers = 50,
        )

    private fun eventually(what: String, timeout: Duration = 5.seconds, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    companion object {
        @TempDir
        lateinit var directory: Path

        private val certificates: TestCertificates by lazy { TestCertificates.generate(directory) }

        @JvmStatic
        @DynamicPropertySource
        fun tlsProperties(registry: DynamicPropertyRegistry) {
            registry.add("sectors.server.tls.certificate-chain") { certificates.server.certificateChain.toString() }
            registry.add("sectors.server.tls.private-key") { certificates.server.privateKey.toString() }
            registry.add("sectors.server.tls.trusted-certificates") { certificates.server.trustedCertificates.toString() }
        }
    }
}
