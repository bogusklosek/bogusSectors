package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.FrameDecoder
import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.protocol.RequestType
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import io.netty.buffer.ByteBuf
import io.netty.channel.embedded.EmbeddedChannel
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Serializable
@SerialName("test.echo.request")
internal data class EchoRequest(val text: String) : Request<EchoResponse>

@Serializable
@SerialName("test.echo.response")
internal data class EchoResponse(val text: String)

@Serializable
@SerialName("test.notice")
internal data class Notice(val text: String) : Message

@Serializable
@SerialName("test.stray")
internal data class Stray(val text: String) : Message

internal val DIRECT_EXECUTOR: Executor = Executor { task -> task.run() }

internal fun testCatalog(): PacketTypes = PacketTypes(
    listOf(
        RequestType.of<ProxyRegisterRequest, ProxyRegisterResponse>(),
        RequestType.of<EchoRequest, EchoResponse>(),
        MessageType.of<Notice>(),
    ),
)

internal fun testSettings(
    side: ConnectionSide,
    requestTimeout: Duration = 5.seconds,
    readIdleTimeout: Duration = 5.seconds,
    pingInterval: Duration = 1.seconds,
    registrationTimeout: Duration = 5.seconds,
): ConnectionSettings = ConnectionSettings(
    side = side,
    maxFrameBytes = 64 * 1024,
    requestTimeout = requestTimeout,
    readIdleTimeout = readIdleTimeout,
    pingInterval = pingInterval,
    registrationTimeout = registrationTimeout,
)

internal class TestPeer(val channel: EmbeddedChannel, val handler: ConnectionHandler) {
    val connection: Connection
        get() = handler.connection
}

internal fun testPeer(
    settings: ConnectionSettings,
    packets: PacketTypes = testCatalog(),
    handlers: PacketHandlers = PacketHandlers.Builder(packets).build(),
    executor: Executor = DIRECT_EXECUTOR,
    listener: ConnectionListener = ConnectionListener { },
): TestPeer {
    val handler = ConnectionHandler(
        settings = settings,
        packets = packets,
        handlers = handlers,
        handlerExecutor = executor,
        listener = listener,
    )
    return TestPeer(channel = EmbeddedChannel(FrameDecoder(settings.maxFrameBytes, handler), handler), handler = handler)
}

/** A connected client and server, with no sockets: [settle] moves the bytes and runs the event loops. */
internal class ConnectionPair(val client: TestPeer, val server: TestPeer) {
    fun settle() {
        while (true) {
            client.channel.runPendingTasks()
            server.channel.runPendingTasks()
            val moved = transfer(from = client.channel, to = server.channel) or transfer(from = server.channel, to = client.channel)
            if (!moved) return
        }
    }

    /** Runs the sender's event loop and hands its bytes over, without running the other side's loop. */
    fun deliver(from: TestPeer, to: TestPeer) {
        from.channel.runPendingTasks()
        transfer(from = from.channel, to = to.channel)
    }

    fun release() {
        client.channel.finishAndReleaseAll()
        server.channel.finishAndReleaseAll()
    }

    private fun transfer(from: EmbeddedChannel, to: EmbeddedChannel): Boolean {
        var moved = false
        while (true) {
            val bytes = from.readOutbound<ByteBuf>() ?: break
            // Not writeInbound: that would also run the receiver's pending tasks and start its drain too early.
            if (to.isActive) to.pipeline().fireChannelRead(bytes) else bytes.release()
            moved = true
        }
        return moved
    }
}

internal fun connectionPair(
    serverPackets: PacketTypes = testCatalog(),
    clientPackets: PacketTypes = testCatalog(),
    serverHandlers: PacketHandlers = PacketHandlers.Builder(serverPackets).build(),
    clientHandlers: PacketHandlers = PacketHandlers.Builder(clientPackets).build(),
    serverExecutor: Executor = DIRECT_EXECUTOR,
    clientExecutor: Executor = DIRECT_EXECUTOR,
    serverSettings: ConnectionSettings = testSettings(side = ConnectionSide.SERVER),
    clientSettings: ConnectionSettings = testSettings(side = ConnectionSide.CLIENT),
    serverListener: ConnectionListener = ConnectionListener { },
    clientListener: ConnectionListener = ConnectionListener { },
): ConnectionPair = ConnectionPair(
    client = testPeer(
        settings = clientSettings,
        packets = clientPackets,
        handlers = clientHandlers,
        executor = clientExecutor,
        listener = clientListener,
    ),
    server = testPeer(
        settings = serverSettings,
        packets = serverPackets,
        handlers = serverHandlers,
        executor = serverExecutor,
        listener = serverListener,
    ),
)

/** The failure a completed future holds, read without blocking. */
internal fun failureOf(future: CompletableFuture<*>): Throwable? =
    if (future.isDone) future.handle { _, failure -> failure }.join() else null

internal fun echoHandler(): RequestHandler<EchoRequest, EchoResponse> =
    RequestHandler { request, _ -> CompletableFuture.completedFuture(EchoResponse(text = request.text)) }

/** Answers REGISTER with [accepted] and serves [echo]; the catalog is the one the handlers are built for. */
internal fun acceptingHandlers(
    packets: PacketTypes = testCatalog(),
    accepted: Boolean = true,
    echo: RequestHandler<EchoRequest, EchoResponse> = echoHandler(),
): PacketHandlers = PacketHandlers.Builder(packets)
    .onRequest(ProxyRegisterRequest::class) { _, _ -> CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = accepted)) }
    .onRequest(EchoRequest::class, echo)
    .build()

internal fun <T> CompletableFuture<T>.value(): T = get(5, TimeUnit.SECONDS)
