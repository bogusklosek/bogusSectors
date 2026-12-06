package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.EnvelopeCodec
import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.protocol.RequestType
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.ChannelPromise
import io.netty.util.ReferenceCountUtil
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class ConnectionTest {
    private val pairs = mutableListOf<ConnectionPair>()

    @AfterTest
    fun releaseBuffers() {
        pairs.forEach { it.release() }
    }

    private fun pair(
        serverHandlers: PacketHandlers = acceptingHandlers(),
        clientHandlers: PacketHandlers = acceptingHandlers(),
        clientPackets: PacketTypes = testCatalog(),
        clientSettings: ConnectionSettings = testSettings(side = ConnectionSide.CLIENT),
        serverExecutor: Executor = DIRECT_EXECUTOR,
        clientExecutor: Executor = DIRECT_EXECUTOR,
        clientListener: ConnectionListener = ConnectionListener { _ -> },
    ): ConnectionPair = connectionPair(
        serverHandlers = serverHandlers,
        clientHandlers = clientHandlers,
        clientPackets = clientPackets,
        clientSettings = clientSettings,
        serverExecutor = serverExecutor,
        clientExecutor = clientExecutor,
        clientListener = clientListener,
    ).also { pairs += it }

    private fun ConnectionPair.register() {
        client.connection.register(ProxyRegisterRequest)
        settle()
    }

    @Test
    fun clientRequestGetsServerResponseAfterRegistration() {
        val pair = pair()
        pair.register()

        val response = pair.client.connection.request(EchoRequest(text = "hello"))
        pair.settle()

        assertEquals(expected = "hello", actual = response.value().text)
    }

    @Test
    fun serverRequestGetsClientResponse() {
        val pair = pair()

        val response = pair.server.connection.request(EchoRequest(text = "from server"))
        pair.settle()

        assertEquals(expected = "from server", actual = response.value().text)
    }

    @Test
    fun registrationResponseIsDeliveredToTheClient() {
        val pair = pair()

        val response = pair.client.connection.register(ProxyRegisterRequest)
        pair.settle()

        assertTrue(response.value().accepted)
    }

    @Test
    fun failedHandlerFutureReachesClientAsHandlerFailed() {
        val pair = pair(serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture.failedFuture(IllegalStateException("boom")) }))
        pair.register()

        val response = pair.client.connection.request(EchoRequest(text = "x"))
        pair.settle()

        val failure = assertIs<RemoteException>(failureOf(response))
        assertEquals(expected = ErrorCode.HANDLER_FAILED, actual = failure.code)
        assertEquals(expected = "boom", actual = failure.message)
    }

    @Test
    fun throwingHandlerReachesClientAsHandlerFailed() {
        val pair = pair(serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> error("kaboom") }))
        pair.register()

        val response = pair.client.connection.request(EchoRequest(text = "x"))
        pair.settle()

        val failure = assertIs<RemoteException>(failureOf(response))
        assertEquals(expected = ErrorCode.HANDLER_FAILED, actual = failure.code)
        assertEquals(expected = "kaboom", actual = failure.message)
    }

    @Test
    fun unknownRequestTypeFailsWithUnknownTypeAndKeepsTheConnectionOpen() {
        val serverHandlers = PacketHandlers.Builder(testCatalog())
            .onRequest(ProxyRegisterRequest::class) { _, _ -> CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = true)) }
            .build()
        val pair = pair(serverHandlers = serverHandlers)
        pair.register()

        val first = pair.client.connection.request(EchoRequest(text = "x"))
        pair.settle()
        val second = pair.client.connection.request(EchoRequest(text = "y"))
        pair.settle()

        assertEquals(expected = ErrorCode.UNKNOWN_TYPE, actual = assertIs<RemoteException>(failureOf(first)).code)
        assertEquals(expected = ErrorCode.UNKNOWN_TYPE, actual = assertIs<RemoteException>(failureOf(second)).code)
        assertTrue(pair.client.connection.isOpen)
        assertTrue(pair.server.connection.isOpen)
    }

    @Test
    fun requestTimesOutOnTheTickAndALateResponseIsIgnored() {
        val held = mutableListOf<CompletableFuture<EchoResponse>>()
        val pair = pair(
            serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture<EchoResponse>().also { held += it } }),
            clientSettings = testSettings(side = ConnectionSide.CLIENT, requestTimeout = 1.seconds),
        )
        pair.register()
        val response = pair.client.connection.request(EchoRequest(text = "slow"))
        pair.settle()

        pair.client.channel.advanceTimeBy(1000, TimeUnit.MILLISECONDS)
        pair.client.channel.runScheduledPendingTasks()
        assertFalse(response.isDone)

        pair.client.channel.advanceTimeBy(200, TimeUnit.MILLISECONDS)
        pair.client.channel.runScheduledPendingTasks()
        assertIs<RequestTimeoutException>(failureOf(response))
        assertEquals(expected = 0, actual = pair.client.connection.pendingRequests)

        held.single().complete(EchoResponse(text = "too late"))
        pair.settle()
        assertTrue(pair.client.connection.isOpen)
    }

    @Test
    fun closeFailsEveryPendingRequestWithTheSameException() {
        val pair = pair(serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture() }))
        pair.register()
        val first = pair.client.connection.request(EchoRequest(text = "a"))
        val second = pair.client.connection.request(EchoRequest(text = "b"))
        pair.settle()
        assertEquals(expected = 2, actual = pair.client.connection.pendingRequests)

        pair.client.connection.close()
        pair.settle()

        val firstFailure = assertIs<ConnectionClosedException>(failureOf(first))
        assertSame(expected = firstFailure, actual = failureOf(second))
        assertEquals(expected = 0, actual = pair.client.connection.pendingRequests)
        assertFalse(pair.client.connection.isOpen)
    }

    @Test
    fun requestAfterCloseFailsImmediatelyAndSendReturnsFalse() {
        val pair = pair()
        pair.register()
        pair.client.connection.close()
        pair.settle()

        val request = pair.client.connection.request(EchoRequest(text = "late"))

        assertIs<RequestNotSentException>(failureOf(request))
        assertFalse(pair.client.connection.send(Notice(text = "late")))
    }

    @Test
    fun requestWrittenBeforeTheChannelClosesFailsWithConnectionClosed() {
        val pair = pair(serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture() }))
        pair.register()
        val written = pair.client.connection.request(EchoRequest(text = "written"))
        pair.settle()

        pair.client.channel.close()

        assertIs<ConnectionClosedException>(failureOf(written))
    }

    @Test
    fun messagesReachTheHandlersOfBothSides() {
        val serverNotices = ConcurrentLinkedQueue<String>()
        val clientNotices = ConcurrentLinkedQueue<String>()
        val pair = pair(
            serverHandlers = PacketHandlers.Builder(testCatalog())
                .onRequest(ProxyRegisterRequest::class) { _, _ -> CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = true)) }
                .onMessage(Notice::class) { message, _ -> serverNotices += message.text }
                .build(),
            clientHandlers = PacketHandlers.Builder(testCatalog())
                .onMessage(Notice::class) { message, _ -> clientNotices += message.text }
                .build(),
        )
        pair.register()

        assertTrue(pair.client.connection.send(Notice(text = "to server")))
        assertTrue(pair.server.connection.send(Notice(text = "to client")))
        pair.settle()

        assertEquals(expected = listOf("to server"), actual = serverNotices.toList())
        assertEquals(expected = listOf("to client"), actual = clientNotices.toList())
    }

    @Test
    fun unknownMessageTypeIsDroppedAndTheConnectionStaysOpen() {
        val pair = pair(
            clientPackets = PacketTypes(
                listOf(
                    RequestType.of<ProxyRegisterRequest, ProxyRegisterResponse>(),
                    RequestType.of<EchoRequest, EchoResponse>(),
                    MessageType.of<Notice>(),
                    MessageType.of<Stray>(),
                ),
            ),
        )
        pair.register()

        assertTrue(pair.client.connection.send(Stray(text = "nobody handles this")))
        pair.settle()

        assertTrue(pair.server.connection.isOpen)
        assertTrue(pair.client.connection.isOpen)
    }

    @Test
    fun goAwayFromPeerSetsReceivedGoAwayAndClosesTheConnection() {
        val pair = pair()
        pair.register()

        pair.server.connection.close(GoAwayReason.REPLACED)
        pair.settle()

        assertEquals(expected = GoAwayReason.REPLACED, actual = pair.client.connection.receivedGoAway)
        assertFalse(pair.client.connection.isOpen)
    }

    @Test
    fun closeRunsTheListenerOnceAndPendingRequestsCountBackToZero() {
        val closes = AtomicInteger()
        val pair = pair(clientListener = ConnectionListener { _ -> closes.incrementAndGet() })
        pair.register()

        pair.client.connection.close()
        pair.client.connection.close()
        pair.settle()

        assertEquals(expected = 1, actual = closes.get())
        assertEquals(expected = 0, actual = pair.client.connection.pendingRequests)
    }

    @Test
    fun pendingRequestsGoUpAndBackDownWhenTheResponseArrives() {
        val held = mutableListOf<CompletableFuture<EchoResponse>>()
        val pair = pair(serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture<EchoResponse>().also { held += it } }))
        pair.register()

        pair.client.connection.request(EchoRequest(text = "a"))
        pair.settle()
        assertEquals(expected = 1, actual = pair.client.connection.pendingRequests)

        held.single().complete(EchoResponse(text = "a"))
        pair.settle()
        assertEquals(expected = 0, actual = pair.client.connection.pendingRequests)
    }

    @Test
    fun responseCompletedFromAnotherThreadReachesTheClient() {
        val held = mutableListOf<CompletableFuture<EchoResponse>>()
        val pair = pair(serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture<EchoResponse>().also { held += it } }))
        pair.register()
        val response = pair.client.connection.request(EchoRequest(text = "later"))
        pair.settle()

        val completer = Thread { held.single().complete(EchoResponse(text = "later")) }
        completer.start()
        completer.join()
        pair.settle()

        assertEquals(expected = "later", actual = response.value().text)
    }

    @Test
    fun responseQueuedBeforeCloseIsWrittenBeforeTheGoAway() {
        val pair = pair()
        pair.register()
        val response = pair.client.connection.request(EchoRequest(text = "queued"))
        pair.deliver(from = pair.client, to = pair.server)

        pair.server.connection.close()
        pair.settle()

        assertEquals(expected = "queued", actual = response.value().text)
        assertEquals(expected = GoAwayReason.SHUTDOWN, actual = pair.client.connection.receivedGoAway)
        assertFalse(pair.client.channel.isActive)
    }

    @Test
    fun responseArrivingAfterCloseCompletesThePendingRequest() {
        val held = mutableListOf<CompletableFuture<EchoResponse>>()
        val pair = pair(
            serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture<EchoResponse>().also { held += it } }),
        )
        pair.register()
        val response = pair.client.connection.request(EchoRequest(text = "late"))
        pair.deliver(from = pair.client, to = pair.server)

        pair.client.connection.close()
        held.single().complete(EchoResponse(text = "late"))
        pair.deliver(from = pair.server, to = pair.client)

        assertEquals(expected = "late", actual = response.value().text)
        pair.settle()
    }

    @Test
    fun stalledGracefulCloseIsForcedOnceTheRequestTimeoutPasses() {
        val held = mutableListOf<CompletableFuture<EchoResponse>>()
        val pair = pair(
            serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture<EchoResponse>().also { held += it } }),
            clientSettings = testSettings(side = ConnectionSide.CLIENT, requestTimeout = 1.seconds),
        )
        pair.register()
        val pending = pair.client.connection.request(EchoRequest(text = "never answered"))
        pair.settle()
        val channel = pair.client.channel
        val pipeline = channel.pipeline()

        channel.advanceTimeBy(300, TimeUnit.MILLISECONDS)
        channel.runScheduledPendingTasks()
        pipeline.addBefore(pipeline.context(pair.client.handler).name(), null, StalledWrites())
        pair.client.connection.close()
        channel.runPendingTasks()
        assertFalse(pair.client.connection.isOpen)

        channel.advanceTimeBy(700, TimeUnit.MILLISECONDS)
        channel.runScheduledPendingTasks()
        assertFalse(pending.isDone)
        assertTrue(channel.isActive)

        channel.advanceTimeBy(100, TimeUnit.MILLISECONDS)
        channel.runScheduledPendingTasks()
        assertIs<RequestTimeoutException>(failureOf(pending))
        assertTrue(channel.isActive)

        channel.advanceTimeBy(200, TimeUnit.MILLISECONDS)
        channel.runScheduledPendingTasks()
        assertFalse(channel.isActive)
    }

    @Test
    fun closeListenerRetriesUntilTheHandlerExecutorAcceptsIt() {
        var rejections = 0
        val executor = Executor { task ->
            if (rejections < 2) {
                rejections++
                throw RejectedExecutionException("handler executor is full")
            }
            task.run()
        }
        val closes = AtomicInteger()
        val pair = pair(clientExecutor = executor, clientListener = ConnectionListener { _ -> closes.incrementAndGet() })
        pair.register()

        // EmbeddedChannel.close() cancels its scheduled tasks, so the close comes from the peer's GOAWAY instead.
        pair.server.connection.close()
        pair.settle()
        repeat(5) {
            pair.client.channel.advanceTimeBy(100, TimeUnit.MILLISECONDS)
            pair.client.channel.runScheduledPendingTasks()
        }

        assertEquals(expected = 2, actual = rejections)
        assertEquals(expected = 1, actual = closes.get())
    }

    @Test
    fun malformedRequestPayloadFailsWithMalformedPayloadAndKeepsTheConnectionOpen() {
        val pair = pair()
        pair.register()
        val request = pair.client.connection.request(EchoRequest(text = "x"))
        val requestId = takeRequestId(pair)
        val typeId = checkNotNull(pair.client.handler.packets.byClass(EchoRequest::class.java)) { "EchoRequest is not in the catalog" }.typeId
        val garbage = Unpooled.buffer()
        EnvelopeCodec.writeRequest(out = garbage, requestId = requestId, typeId = typeId, payload = byteArrayOf(-1, -1))
        pair.server.channel.pipeline().fireChannelRead(garbage)
        pair.settle()

        assertEquals(expected = ErrorCode.MALFORMED_PAYLOAD, actual = assertIs<RemoteException>(failureOf(request)).code)
        assertTrue(pair.client.connection.isOpen)
        assertTrue(pair.server.connection.isOpen)
    }

    @Test
    fun malformedResponsePayloadFailsTheRequestAndKeepsTheConnectionOpen() {
        val pair = pair()
        pair.register()
        val request = pair.client.connection.request(EchoRequest(text = "x"))
        val requestId = takeRequestId(pair)
        val garbage = Unpooled.buffer()
        EnvelopeCodec.writeResponse(out = garbage, requestId = requestId, payload = byteArrayOf(-1, -1))
        pair.client.channel.pipeline().fireChannelRead(garbage)

        assertNotNull(failureOf(request))
        assertTrue(pair.client.connection.isOpen)
        assertTrue(pair.server.connection.isOpen)
    }

    @Test
    fun responseOverTheFrameLimitFailsWithHandlerFailedAndKeepsTheConnectionOpen() {
        val pair = pair(
            serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture.completedFuture(EchoResponse(text = "x".repeat(70 * 1024))) }),
        )
        pair.register()

        val response = pair.client.connection.request(EchoRequest(text = "big"))
        pair.settle()

        val failure = assertIs<RemoteException>(failureOf(response))
        assertEquals(expected = ErrorCode.HANDLER_FAILED, actual = failure.code)
        assertTrue(pair.client.connection.isOpen)
        assertTrue(pair.server.connection.isOpen)
    }

    @Test
    fun responseThatCannotBeEncodedFailsWithHandlerFailedAndKeepsTheConnectionOpen() {
        val catalog = PacketTypes(
            listOf(
                RequestType.of<ProxyRegisterRequest, ProxyRegisterResponse>(),
                RequestType.of<UnencodableRequest, UnencodableResponse>(),
            ),
        )
        val serverHandlers = PacketHandlers.Builder(catalog)
            .onRequest(ProxyRegisterRequest::class) { _, _ -> CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = true)) }
            .onRequest(UnencodableRequest::class) { _, _ -> CompletableFuture.completedFuture(UnencodableResponse()) }
            .build()
        val pair = pair(serverHandlers = serverHandlers, clientPackets = catalog)
        pair.register()

        val response = pair.client.connection.request(UnencodableRequest)
        pair.settle()

        val failure = assertIs<RemoteException>(failureOf(response))
        assertEquals(expected = ErrorCode.HANDLER_FAILED, actual = failure.code)
        assertEquals(expected = "cannot encode this response", actual = failure.message)
        assertTrue(pair.client.connection.isOpen)
        assertTrue(pair.server.connection.isOpen)
    }

    private fun takeRequestId(pair: ConnectionPair): Int {
        pair.client.channel.runPendingTasks()
        val frame = checkNotNull(pair.client.channel.readOutbound<ByteBuf>()) { "the client wrote no REQUEST frame" }
        val requestId = frame.getInt(LENGTH_PREFIX_BYTES + 1)
        frame.release()
        return requestId
    }

    @Serializable
    @SerialName("test.unencodable.request")
    private data object UnencodableRequest : Request<UnencodableResponse>

    @Serializable(with = UnencodableResponseSerializer::class)
    private class UnencodableResponse

    // The codec cannot encode this response, so the server must answer HANDLER_FAILED.
    private object UnencodableResponseSerializer : KSerializer<UnencodableResponse> {
        override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("test.unencodable.response", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: UnencodableResponse) {
            error("cannot encode this response")
        }

        override fun deserialize(decoder: Decoder): UnencodableResponse = error("never decoded")
    }

    // Drops every write and never completes its promise, like a peer that stopped reading.
    private class StalledWrites : ChannelOutboundHandlerAdapter() {
        override fun write(ctx: ChannelHandlerContext, msg: Any, promise: ChannelPromise) {
            ReferenceCountUtil.release(msg)
        }
    }
}

