package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import io.netty.bootstrap.Bootstrap
import io.netty.channel.Channel
import io.netty.channel.ChannelInitializer
import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.handler.ssl.SslContext
import io.netty.handler.ssl.SslHandler
import io.netty.handler.ssl.SslProvider
import java.net.InetAddress
import java.util.concurrent.BlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// Test-only client: one production pipeline on its own event loop, with the channel exposed for the tests.
internal class TestClient(
    port: Int,
    sslContext: SslContext,
    transport: TransportType,
    packets: PacketTypes,
    handlers: PacketHandlers,
    requestTimeout: Duration = 2.seconds,
    readIdleTimeout: Duration = 2.seconds,
) {
    private val resolved = transport.resolve()
    private val group = MultiThreadIoEventLoopGroup(1, resolved.ioHandlerFactory)
    private lateinit var connectionHandler: ConnectionHandler
    private val sslHandler: SslHandler
    val channel: Channel

    val connection: Connection
        get() = connectionHandler.connection

    init {
        val connect = Bootstrap()
            .group(group)
            .channel(resolved.socketChannelClass)
            .handler(object : ChannelInitializer<Channel>() {
                override fun initChannel(socket: Channel) {
                    val ssl = sslContext.newHandler(socket.alloc(), "localhost", port)
                    connectionHandler = socket.installConnection(
                        sslHandler = ssl,
                        settings = testSettings(
                            side = ConnectionSide.CLIENT,
                            requestTimeout = requestTimeout,
                            readIdleTimeout = readIdleTimeout,
                        ),
                        packets = packets,
                        handlers = handlers,
                        handlerExecutor = DIRECT_EXECUTOR,
                        listener = ConnectionListener { },
                    )
                }
            })
            .connect(InetAddress.getLoopbackAddress(), port)
        channel = connect.channel()
        check(connect.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) && connect.isSuccess) { "connect to port $port failed" }
        sslHandler = channel.pipeline().get(SslHandler::class.java)
    }

    /** Throws when the TLS handshake fails or does not finish in time. */
    fun awaitHandshake() {
        sslHandler.handshakeFuture().get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    fun shutDown() {
        channel.close().await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        group.shutdownGracefully(0, 1, TimeUnit.SECONDS).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private companion object {
        const val TIMEOUT_SECONDS = 5L
    }
}

internal val REQUEST_TIMEOUT: Duration = 2.seconds
internal const val TEST_MAX_FRAME_BYTES = 64 * 1024
private val FLOOD_TIMEOUT: Duration = 20.seconds
private const val STALL_MILLIS = 300L

internal fun testServerSettings(
    certificates: TestCertificates,
    transport: TransportType,
    port: Int = 0,
    registrationTimeout: Duration = 5.seconds,
    readIdleTimeout: Duration = REQUEST_TIMEOUT,
): PacketServerSettings = PacketServerSettings(
    bindAddress = "127.0.0.1",
    port = port,
    tls = certificates.server,
    sslProvider = SslProvider.JDK,
    transport = transport,
    maxFrameBytes = TEST_MAX_FRAME_BYTES,
    handshakeTimeout = 5.seconds,
    registrationTimeout = registrationTimeout,
    readIdleTimeout = readIdleTimeout,
    requestTimeout = REQUEST_TIMEOUT,
    ioThreads = 2,
    handlerThreads = 4,
    handlerQueueCapacity = 1024,
)

// Hands each registered server-side connection to the test, which then sends to that client.
internal fun registeringHandlers(
    packets: PacketTypes,
    registered: BlockingQueue<Connection>,
    echo: RequestHandler<EchoRequest, EchoResponse> = echoHandler(),
): PacketHandlers = PacketHandlers.Builder(packets)
    .onRequest(ProxyRegisterRequest::class) { _, connection ->
        registered.add(connection)
        CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = true))
    }
    .onRequest(EchoRequest::class, echo)
    .build()

internal fun TestClient.registered(): TestClient {
    awaitHandshake()
    check(connection.register(ProxyRegisterRequest).value().accepted) { "registration was refused" }
    return this
}

// Paced, so the server reads one request at a time and stops at its watermark instead of overshooting its backlog cap.
// A refusal only counts once it lasts STALL_MILLIS: a short one is the client's own write watermark, not a stalled peer.
internal fun floodUntilStalled(client: TestClient, text: String) {
    val deadline = System.nanoTime() + FLOOD_TIMEOUT.inWholeNanoseconds
    var refusedSince = 0L
    while (true) {
        check(System.nanoTime() < deadline) { "the client was never stalled" }
        val future = client.connection.request(EchoRequest(text = text))
        if (future.isDone && failureOf(future) is OverloadedException) {
            if (refusedSince == 0L) refusedSince = System.nanoTime()
            if (System.nanoTime() - refusedSince > STALL_MILLIS * 1_000_000) return
        } else {
            refusedSince = 0L
        }
        Thread.sleep(1)
    }
}

// A refusal from the local queue is transient, so the flood pauses and retries until it has sent [count] requests.
internal fun flood(client: TestClient, text: String, count: Int) {
    val deadline = System.nanoTime() + FLOOD_TIMEOUT.inWholeNanoseconds
    var sent = 0
    while (sent < count) {
        check(System.nanoTime() < deadline) { "flood stalled after $sent requests" }
        val future = client.connection.request(EchoRequest(text = text))
        if (future.isDone && failureOf(future) is OverloadedException) Thread.sleep(1) else sent++
    }
}
