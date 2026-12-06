package dev.klosek.sectors.common.connection

import io.netty.handler.ssl.SslProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.BlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val FLOOD_REQUESTS = 1_000
private const val ECHO_REQUESTS = 32
private const val ECHO_TEXT_BYTES = 1024
private const val NOTICE_TEXT_BYTES = 4 * 1024
private const val INBOUND_REQUESTS = 40
private const val INBOUND_TEXT_BYTES = 16 * 1024
private val FILL_TIMEOUT: Duration = 10.seconds
private val LONG_IDLE: Duration = 30.seconds

class PacketServerBackpressureTest {
    private val packets = testCatalog()
    private val servers = mutableListOf<PacketServer>()
    private val clients = mutableListOf<TestClient>()

    @AfterTest
    fun stopEverything() {
        clients.forEach { it.shutDown() }
        servers.forEach { it.close().value() }
    }

    @Test
    fun nonReadingPeerIsClosedAtTheBacklogCap(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val closed = CountDownLatch(1)
        val server = startServer(certificates, listener = ConnectionListener { closed.countDown() })
        val client = connect(certificates, server.port).registered()

        client.channel.config().isAutoRead = false
        flood(client, text = "x".repeat(16 * 1024), count = FLOOD_REQUESTS)

        assertTrue(closed.await(10, TimeUnit.SECONDS), "the server did not close the non-reading peer")
        // The peer never reads, so it only notices the close through its own read-idle timeout.
        assertTrue(client.channel.closeFuture().await(10, TimeUnit.SECONDS))
    }

    @Test
    fun healthyPeerOverItsWatermarkGetsEveryQueuedAnswer(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val gate = CompletableFuture<Void>()
        val serverRequests = AtomicInteger()
        val registrations = LinkedBlockingQueue<Connection>()
        val server = startServer(
            certificates,
            registrations = registrations,
            echo = RequestHandler<EchoRequest, EchoResponse> { request, _ ->
                serverRequests.incrementAndGet()
                gate.thenApply { EchoResponse(text = request.text) }
            },
            readIdleTimeout = LONG_IDLE,
        )
        val notices = AtomicInteger()
        val client = connect(
            certificates,
            server.port,
            handlers = PacketHandlers.Builder(packets).onMessage(Notice::class) { _, _ -> notices.incrementAndGet() }.build(),
            requestTimeout = 5.seconds,
            readIdleTimeout = LONG_IDLE,
        ).registered()
        val serverSide = registrations.poll(5, TimeUnit.SECONDS) ?: error("the server did not see the registration")

        val payload = "x".repeat(ECHO_TEXT_BYTES)
        val answers = List(ECHO_REQUESTS) { client.connection.request(EchoRequest(text = payload)) }
        awaitAtLeast(serverRequests, ECHO_REQUESTS)
        client.channel.config().isAutoRead = false
        val accepted = fillUntilRefused(serverSide, text = "n".repeat(NOTICE_TEXT_BYTES))
        assertFalse(serverSide.send(Notice(text = "refused")), "send() accepts, so the server is not over its watermark")

        gate.complete(null)
        Thread.sleep(500)
        assertTrue(serverSide.isOpen, "the backlog cap closed the connection")

        client.channel.config().isAutoRead = true
        for (answer in answers) assertEquals(expected = payload, actual = answer.value().text)
        awaitAtLeast(notices, accepted)
        assertEquals(expected = accepted, actual = notices.get())
    }

    @Test
    fun everyRequestIsAnsweredOnceTheBlockedHandlersFinish(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val latch = CountDownLatch(1)
        val server = startServer(
            certificates,
            echo = RequestHandler<EchoRequest, EchoResponse> { _, _ ->
                latch.await()
                CompletableFuture.completedFuture(EchoResponse(text = "answer"))
            },
        )
        val client = connect(certificates, server.port, requestTimeout = LONG_IDLE, readIdleTimeout = LONG_IDLE).registered()
        val payload = "x".repeat(INBOUND_TEXT_BYTES)
        val answers = ConcurrentLinkedQueue<CompletableFuture<EchoResponse>>()
        val sender = Thread {
            repeat(INBOUND_REQUESTS) {
                var answer = client.connection.request(EchoRequest(text = payload))
                while (answer.isDone && failureOf(answer) is OverloadedException) {
                    Thread.sleep(1)
                    answer = client.connection.request(EchoRequest(text = payload))
                }
                answers += answer
            }
        }
        sender.isDaemon = true
        sender.start()

        Thread.sleep(500)
        latch.countDown()
        sender.join(FILL_TIMEOUT.inWholeMilliseconds)
        assertEquals(expected = INBOUND_REQUESTS, actual = answers.size)
        for (answer in answers) assertEquals(expected = "answer", actual = answer.value().text)
    }

    // Paced, so the server's loop drains each message before the next one: the refusal is the watermark, not the queue.
    private fun fillUntilRefused(server: Connection, text: String): Int {
        val deadline = System.nanoTime() + FILL_TIMEOUT.inWholeNanoseconds
        var accepted = 0
        while (server.send(Notice(text = text))) {
            accepted++
            check(System.nanoTime() < deadline) { "send() still accepts after $FILL_TIMEOUT" }
            Thread.sleep(1)
        }
        return accepted
    }

    private fun awaitAtLeast(counter: AtomicInteger, expected: Int) {
        val deadline = System.nanoTime() + 5.seconds.inWholeNanoseconds
        while (counter.get() < expected) {
            check(System.nanoTime() < deadline) { "only ${counter.get()} of $expected arrived within 5 s" }
            Thread.sleep(5)
        }
    }

    private fun startServer(
        certificates: TestCertificates,
        listener: ConnectionListener = ConnectionListener { },
        registrations: BlockingQueue<Connection> = LinkedBlockingQueue(),
        echo: RequestHandler<EchoRequest, EchoResponse> = echoHandler(),
        readIdleTimeout: Duration = REQUEST_TIMEOUT,
    ): PacketServer = PacketServer(
        settings = testServerSettings(certificates, transport = TransportType.NIO, readIdleTimeout = readIdleTimeout),
        packets = packets,
        handlers = registeringHandlers(packets, registrations, echo),
        listener = listener,
    ).also { servers += it }.apply { start().value() }

    private fun connect(
        certificates: TestCertificates,
        port: Int,
        handlers: PacketHandlers = acceptingHandlers(packets = packets),
        requestTimeout: Duration = REQUEST_TIMEOUT,
        readIdleTimeout: Duration = REQUEST_TIMEOUT,
    ): TestClient = TestClient(
        port = port,
        sslContext = certificates.client.clientContext(SslProvider.JDK),
        transport = TransportType.NIO,
        packets = packets,
        handlers = handlers,
        requestTimeout = requestTimeout,
        readIdleTimeout = readIdleTimeout,
    ).also { clients += it }
}
