package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.GoAwayReason
import io.netty.channel.epoll.Epoll
import io.netty.channel.uring.IoUring
import io.netty.handler.ssl.SslContext
import io.netty.handler.ssl.SslContextBuilder
import io.netty.handler.ssl.SslProvider
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.BlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class PacketServerTest {
    private val packets = testCatalog()
    private val servers = mutableListOf<PacketServer>()
    private val clients = mutableListOf<TestClient>()

    @AfterTest
    fun stopEverything() {
        clients.forEach { it.shutDown() }
        servers.forEach { it.close().value() }
    }

    @Test
    fun roundTripWorksInBothDirectionsOverNio(@TempDir directory: Path) {
        assertRoundTrip(TransportType.NIO, directory)
    }

    @Test
    fun roundTripWorksInBothDirectionsOverEpoll(@TempDir directory: Path) {
        assumeTrue(Epoll.isAvailable())
        assertRoundTrip(TransportType.EPOLL, directory)
    }

    @Test
    fun roundTripWorksInBothDirectionsOverIoUring(@TempDir directory: Path) {
        assumeTrue(IoUring.isAvailable())
        assertRoundTrip(TransportType.IO_URING, directory)
    }

    @Test
    fun clientWithoutCertificateIsClosed(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val server = server(certificates)
        val anonymous = SslContextBuilder
            .forClient()
            .trustManager(certificates.client.trustedCertificates.toFile())
            .build()
        val client = client(certificates, server.port, sslContext = anonymous)
        assertTrue(client.channel.closeFuture().await(5, TimeUnit.SECONDS))
    }

    @Test
    fun connectionThatNeverRegistersIsClosedAfterTheRegistrationTimeout(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val server = server(certificates, registrationTimeout = 300.milliseconds)
        val client = client(certificates, server.port)
        client.awaitHandshake()
        val started = System.nanoTime()
        assertTrue(client.channel.closeFuture().await(3, TimeUnit.SECONDS))
        // The read-idle timeout is 2 s: closing well before that shows the registration timer did it.
        assertTrue((System.nanoTime() - started) < 2.seconds.inWholeNanoseconds)
    }

    @Test
    fun closeSendsGoAwayToEveryClientReleasesThreadsAndFreesThePort(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val server = server(certificates)
        val port = server.port
        val first = client(certificates, port).registered()
        val second = client(certificates, port).registered()

        server.close().value()

        for (client in listOf(first, second)) {
            assertTrue(client.channel.closeFuture().await(5, TimeUnit.SECONDS))
            assertEquals(expected = GoAwayReason.SHUTDOWN, actual = client.connection.receivedGoAway)
        }
        awaitNoServerThreads()
        server(certificates, port = port)
    }

    @Test
    fun closeCompletesWithinRequestTimeoutWhenTheClientStopsReading(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val registered = LinkedBlockingQueue<Connection>()
        val server = server(certificates, registered = registered)
        val client = client(certificates, server.port, readIdleTimeout = 30.seconds).registered()
        val serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")
        client.channel.config().isAutoRead = false
        floodUntilStalled(client, text = "x".repeat(16 * 1024))
        assertTrue(serverSide.isOpen)

        val started = System.nanoTime()
        server.close().get((REQUEST_TIMEOUT + 2.seconds).inWholeMilliseconds, TimeUnit.MILLISECONDS)
        // The GOAWAY cannot be flushed, so the close must be the forced one after the request timeout.
        assertTrue(System.nanoTime() - started >= (REQUEST_TIMEOUT - 500.milliseconds).inWholeNanoseconds)
    }

    @Test
    fun everyIssuedRequestCompletesWhileTheServerClosesTheConnection(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val registered = LinkedBlockingQueue<Connection>()
        val server = server(certificates, registered = registered)
        val client = client(certificates, server.port).registered()
        val serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")
        val issued = ConcurrentLinkedQueue<CompletableFuture<EchoResponse>>()
        val workers = List(WORKERS) {
            Thread {
                repeat(REQUESTS_PER_WORKER) { issued += client.connection.request(EchoRequest(text = "ping")) }
            }
        }
        workers.forEach { it.start() }
        Thread.sleep(100)

        serverSide.close(GoAwayReason.SHUTDOWN)
        workers.forEach { it.join(10_000) }
        val everyFutureDone = CompletableFuture.allOf(*issued.toTypedArray()).handle { _, _ -> Unit }
        everyFutureDone.get((REQUEST_TIMEOUT + 2.seconds).inWholeMilliseconds, TimeUnit.MILLISECONDS)

        assertEquals(expected = issued.size, actual = issued.count { it.isDone })
    }

    private fun assertRoundTrip(transport: TransportType, directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val registered = LinkedBlockingQueue<Connection>()
        val server = server(certificates, transport = transport, registered = registered)
        val client = client(certificates, server.port, transport = transport).registered()
        val serverSide = registered.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")

        assertEquals(expected = "to server", actual = client.connection.request(EchoRequest(text = "to server")).value().text)
        assertEquals(expected = "to client", actual = serverSide.request(EchoRequest(text = "to client")).value().text)
    }

    private fun server(
        certificates: TestCertificates,
        transport: TransportType = TransportType.NIO,
        port: Int = 0,
        registrationTimeout: Duration = 5.seconds,
        registered: BlockingQueue<Connection> = LinkedBlockingQueue(),
    ): PacketServer = PacketServer(
        settings = testServerSettings(certificates, transport = transport, port = port, registrationTimeout = registrationTimeout),
        packets = packets,
        handlers = registeringHandlers(packets, registered),
        listener = ConnectionListener { },
    ).also { servers += it }.apply { start().value() }

    private fun client(
        certificates: TestCertificates,
        port: Int,
        transport: TransportType = TransportType.NIO,
        sslContext: SslContext = certificates.client.clientContext(SslProvider.JDK),
        readIdleTimeout: Duration = REQUEST_TIMEOUT,
    ): TestClient = TestClient(
        port = port,
        sslContext = sslContext,
        transport = transport,
        packets = packets,
        handlers = acceptingHandlers(packets = packets),
        readIdleTimeout = readIdleTimeout,
    ).also { clients += it }

    private fun awaitNoServerThreads() {
        val deadline = System.nanoTime() + 5.seconds.inWholeNanoseconds
        while (serverThreadNames().isNotEmpty()) {
            check(System.nanoTime() < deadline) { "server threads still alive: ${serverThreadNames()}" }
            Thread.sleep(20)
        }
    }

    private fun serverThreadNames(): List<String> =
        Thread.getAllStackTraces().keys.map { it.name }.filter { it.startsWith("sectors-server-") }

    private companion object {
        const val WORKERS = 8
        const val REQUESTS_PER_WORKER = 200
    }
}

