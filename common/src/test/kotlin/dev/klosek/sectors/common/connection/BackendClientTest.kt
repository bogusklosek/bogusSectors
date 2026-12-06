package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import io.netty.handler.ssl.SslProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.ServerSocket
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class BackendClientTest {
    private val packets: PacketTypes = testCatalog()
    private val servers = mutableListOf<PacketServer>()
    private val rawServers = mutableListOf<RawTestServer>()
    private val clients = mutableListOf<BackendClient>()

    @AfterTest
    fun stopEverything() {
        clients.forEach { it.close().value() }
        servers.forEach { it.close().value() }
        rawServers.forEach { it.close() }
    }

    @Test
    fun registersAndExchangesRequestsAndMessagesInBothDirections(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val registered = LinkedBlockingQueue<Connection>()
        val notices = LinkedBlockingQueue<Notice>()
        val handlers = PacketHandlers.Builder(packets)
            .onRequest(ProxyRegisterRequest::class) { _, connection ->
                registered.add(connection)
                CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = true))
            }
            .onRequest(EchoRequest::class, echoHandler())
            .onMessage(Notice::class) { message, _ -> notices.add(message) }
            .build()
        val server = server(certificates, handlers = handlers)
        val client = client(certificates, server.port)
        client.start()
        eventually("REGISTERED") { client.state == ClientState.REGISTERED }

        assertEquals(expected = "to server", actual = client.request(EchoRequest(text = "to server")).value().text)
        val serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")
        assertEquals(expected = "to client", actual = serverSide.request(EchoRequest(text = "to client")).value().text)
        assertTrue(client.send(Notice(text = "hello")))
        assertEquals(expected = Notice(text = "hello"), actual = notices.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun requestsAndSendsFailOutsideRegisteredAndLifecycleCallsAreChecked(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val client = client(certificates, unusedPort())

        val beforeStart = client.request(EchoRequest(text = "early"))
        assertTrue(beforeStart.isDone)
        assertIs<RequestNotSentException>(failureOf(beforeStart))
        assertFalse(client.send(Notice(text = "early")))

        client.start()
        assertFailsWith<IllegalStateException> { client.start() }
        client.close().value()
        assertFailsWith<IllegalStateException> { client.start() }
        assertIs<RequestNotSentException>(failureOf(client.request(EchoRequest(text = "late"))))
        assertFalse(client.send(Notice(text = "late")))
    }

    @Test
    fun reconnectsAndRegistersAgainAfterTheServerRestartsOnTheSamePort(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val first = server(certificates)
        val port = first.port
        val client = client(certificates, port)
        client.start()
        eventually("REGISTERED") { client.state == ClientState.REGISTERED }

        first.close().value()
        eventually("leaving REGISTERED") { client.state != ClientState.REGISTERED }
        server(certificates, port = port)
        val restarted = System.nanoTime()
        eventually("REGISTERED again") { client.state == ClientState.REGISTERED }
        assertTrue(System.nanoTime() - restarted <= 5.seconds.inWholeNanoseconds)
        assertTrue(client.reconnects > 0)
    }

    @Test
    fun keepsRetryingWhileNoServerListensAndRegistersWhenOneAppears(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val port = unusedPort()
        val client = client(certificates, port)
        client.start()
        eventually("reconnect attempts") { client.reconnects >= 3 }
        assertTrue(client.state == ClientState.BACKOFF || client.state == ClientState.CONNECTING)

        server(certificates, port = port)
        eventually("REGISTERED") { client.state == ClientState.REGISTERED }
    }

    @Test
    fun staysClosedWhenTheServerRefusesTheRegistration(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val server = server(certificates, handlers = acceptingHandlers(packets = packets, accepted = false))
        val client = client(certificates, server.port)
        client.start()
        eventually("CLOSED") { client.state == ClientState.CLOSED }

        val reconnects = client.reconnects
        Thread.sleep(1000)
        assertEquals(expected = ClientState.CLOSED, actual = client.state)
        assertEquals(expected = reconnects, actual = client.reconnects)
        client.close().value()
    }

    @Test
    fun closesOnVersionMismatchWithoutReconnecting(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val raw = RawTestServer(certificates = certificates, mode = RawMode.VERSION_MISMATCH).also { rawServers += it }
        val client = client(certificates, raw.port)
        client.start()
        eventually("CLOSED") { client.state == ClientState.CLOSED }

        Thread.sleep(1000)
        assertEquals(expected = 1, actual = raw.acceptedConnections.get())
    }

    @Test
    fun closesWhenAnotherProcessReplacesTheSession(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val registered = LinkedBlockingQueue<Connection>()
        val server = server(certificates, handlers = registeringHandlers(packets, registered))
        val client = client(certificates, server.port)
        client.start()
        eventually("REGISTERED") { client.state == ClientState.REGISTERED }
        val serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")

        serverSide.close(GoAwayReason.REPLACED)
        eventually("CLOSED") { client.state == ClientState.CLOSED }
        val reconnects = client.reconnects
        Thread.sleep(1000)
        assertEquals(expected = reconnects, actual = client.reconnects)
        assertEquals(expected = ClientState.CLOSED, actual = client.state)
    }

    @Test
    fun dropsASilentPeerAfterTheReadIdleTimeoutAndReconnects(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val raw = RawTestServer(certificates = certificates, mode = RawMode.SILENT_AFTER_REGISTER).also { rawServers += it }
        val client = client(certificates, raw.port, readIdleTimeout = 1.seconds)
        client.start()
        eventually("REGISTERED") { client.state == ClientState.REGISTERED }

        eventually("leaving REGISTERED", timeout = 2.seconds) { client.state != ClientState.REGISTERED }
        eventually("a second connection") { raw.acceptedConnections.get() >= 2 }
    }

    @Test
    fun reregistersAfterEachServerSideShutdownAndKeepsOneOpenConnection(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val opened = AtomicInteger(0)
        val closedOnServer = AtomicInteger(0)
        val registered = LinkedBlockingQueue<Connection>()
        val handlers = PacketHandlers.Builder(packets)
            .onRequest(ProxyRegisterRequest::class) { _, connection ->
                opened.incrementAndGet()
                registered.add(connection)
                CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = true))
            }
            .onRequest(EchoRequest::class, echoHandler())
            .build()
        val server = server(certificates, handlers = handlers, listener = ConnectionListener { closedOnServer.incrementAndGet() })
        val client = client(certificates, server.port)
        client.start()
        var serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")

        repeat(5) { round ->
            serverSide.close(GoAwayReason.SHUTDOWN)
            serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the client did not re-register after round ${round + 1}")
        }
        eventually("five server-side closes") { closedOnServer.get() == 5 }
        assertEquals(expected = 1, actual = opened.get() - closedOnServer.get())
        eventually("REGISTERED after the last round") { client.state == ClientState.REGISTERED }
    }

    @Test
    fun closeSendsShutdownToTheServerAndReleasesItsThreads(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val registered = LinkedBlockingQueue<Connection>()
        val closedOnServer = LinkedBlockingQueue<Connection>()
        val server = server(
            certificates,
            handlers = registeringHandlers(packets, registered),
            listener = ConnectionListener { closedOnServer.add(it) },
        )
        val client = client(certificates, server.port)
        client.start()
        eventually("REGISTERED") { client.state == ClientState.REGISTERED }
        val serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")

        val closing = client.close()
        closing.get((REQUEST_TIMEOUT + 2.seconds).inWholeMilliseconds, TimeUnit.MILLISECONDS)
        assertSame(expected = closing, actual = client.close())
        assertSame(expected = serverSide, actual = closedOnServer.poll(5, TimeUnit.SECONDS))
        assertEquals(expected = GoAwayReason.SHUTDOWN, actual = serverSide.receivedGoAway)
        eventually("client threads gone", timeout = 2.seconds) { clientThreadNames().isEmpty() }
    }

    @Test
    fun everyIssuedRequestCompletesWhileTheServerRestarts(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val first = server(certificates)
        val port = first.port
        val client = client(certificates, port)
        client.start()
        eventually("REGISTERED") { client.state == ClientState.REGISTERED }

        val issued = ConcurrentLinkedQueue<CompletableFuture<EchoResponse>>()
        val running = AtomicBoolean(true)
        val workers = List(WORKERS) {
            Thread {
                while (running.get()) {
                    issued += client.request(EchoRequest(text = "ping"))
                    Thread.sleep(1)
                }
            }
        }
        workers.forEach { it.start() }
        Thread.sleep(200)
        first.close().value()
        server(certificates, port = port)
        eventually("REGISTERED again") { client.state == ClientState.REGISTERED }
        running.set(false)
        workers.forEach { it.join(10_000) }

        CompletableFuture.allOf(*issued.toTypedArray()).handle { _, _ -> Unit }
            .get((REQUEST_TIMEOUT + 2.seconds).inWholeMilliseconds, TimeUnit.MILLISECONDS)
        assertEquals(expected = issued.size, actual = issued.count { it.isDone })
        for (future in issued) {
            val failure = failureOf(future)
            assertTrue(
                failure == null || failure is ConnectionClosedException || failure is RequestNotSentException ||
                    failure is OverloadedException || failure is RequestTimeoutException,
                "unexpected failure $failure",
            )
        }
    }

    @Test
    fun anUnresolvableHostFailsTheDialAndCloseStillCompletes(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val client = client(certificates, unusedPort(), host = "sectors-test.invalid")
        client.start()
        eventually("BACKOFF", timeout = 30.seconds) { client.state == ClientState.BACKOFF }
        client.close().value()
    }

    private fun server(
        certificates: TestCertificates,
        port: Int = 0,
        handlers: PacketHandlers = acceptingHandlers(packets = packets),
        listener: ConnectionListener = ConnectionListener { },
    ): PacketServer = PacketServer(
        settings = testServerSettings(certificates, transport = TransportType.NIO, port = port),
        packets = packets,
        handlers = handlers,
        listener = listener,
    ).also { servers += it }.apply { start().value() }

    private fun client(
        certificates: TestCertificates,
        port: Int,
        host: String = "127.0.0.1",
        handlers: PacketHandlers = acceptingHandlers(packets = packets),
        readIdleTimeout: Duration = 1.seconds,
    ): BackendClient = BackendClient(
        settings = BackendClientSettings(
            host = host,
            port = port,
            tls = certificates.client,
            sslProvider = SslProvider.JDK,
            transport = TransportType.NIO,
            maxFrameBytes = TEST_MAX_FRAME_BYTES,
            connectTimeout = 1.seconds,
            handshakeTimeout = 2.seconds,
            requestTimeout = REQUEST_TIMEOUT,
            pingInterval = 200.milliseconds,
            readIdleTimeout = readIdleTimeout,
            reconnectMinDelay = 50.milliseconds,
            reconnectMaxDelay = 500.milliseconds,
            handlerThreads = 2,
        ),
        packets = packets,
        handlers = handlers,
        registration = ProxyRegisterRequest,
    ).also { clients += it }

    private fun unusedPort(): Int = ServerSocket(0).use { it.localPort }

    private fun eventually(what: String, timeout: Duration = 5.seconds, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    private fun clientThreadNames(): List<String> =
        Thread.getAllStackTraces().keys.map { it.name }.filter { it.startsWith("sectors-client-") }

    private companion object {
        const val WORKERS = 8
    }
}
