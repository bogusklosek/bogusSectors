package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.RequestType
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import io.netty.buffer.ByteBuf
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val INBOUND_REQUESTS = 40

class BackpressureTest {
    private val pairs = mutableListOf<ConnectionPair>()
    private val bigText = "x".repeat(16 * 1024)

    @AfterTest
    fun releaseBuffers() {
        pairs.forEach { it.release() }
    }

    private fun pair(
        serverHandlers: PacketHandlers = acceptingHandlers(),
        serverExecutor: Executor = DIRECT_EXECUTOR,
        clientPackets: PacketTypes = testCatalog(),
        serverSettings: ConnectionSettings = testSettings(side = ConnectionSide.SERVER),
    ): ConnectionPair = connectionPair(
        serverHandlers = serverHandlers,
        clientHandlers = acceptingHandlers(),
        clientPackets = clientPackets,
        serverSettings = serverSettings,
        serverExecutor = serverExecutor,
    ).also { pairs += it }

    private fun handlersWithNotices(): PacketHandlers = PacketHandlers.Builder(testCatalog())
        .onRequest(dev.klosek.sectors.common.registration.ProxyRegisterRequest::class) { _, _ ->
            java.util.concurrent.CompletableFuture.completedFuture(dev.klosek.sectors.common.registration.ProxyRegisterResponse(accepted = true))
        }
        .onRequest(EchoRequest::class, echoHandler())
        .onMessage(Notice::class) { _, _ -> }
        .build()

    private fun ConnectionPair.register() {
        client.connection.register(dev.klosek.sectors.common.registration.ProxyRegisterRequest)
        settle()
    }

    private fun ConnectionPair.fillClientQueue() {
        while (client.connection.send(Notice(text = bigText))) {
            // Keeps queuing until the high watermark refuses new work.
        }
    }

    /** Warnings logged by connection handlers while [action] runs. */
    private fun captureWarnings(action: () -> Unit): List<LogRecord> {
        val records = mutableListOf<LogRecord>()
        val sink = object : Handler() {
            override fun publish(record: LogRecord) {
                if (record.level == Level.WARNING) records += record
            }

            override fun flush() {}

            override fun close() {}
        }
        val logger = Logger.getLogger(ConnectionHandler::class.java.name)
        logger.addHandler(sink)
        try {
            action()
        } finally {
            logger.removeHandler(sink)
        }
        return records
    }

    @Test
    fun sendAndRequestRefuseNewWorkOnceTheWatermarkIsReached() {
        val pair = pair()

        var accepted = 0
        while (pair.client.connection.send(Notice(text = bigText))) accepted++

        assertTrue(accepted in 1..20)
        assertFalse(pair.client.connection.send(Notice(text = bigText)))
        val request = pair.client.connection.request(EchoRequest(text = "refused"))
        assertIs<OverloadedException>(failureOf(request))
    }

    @Test
    fun responsesAreStillQueuedAboveTheWatermarkAndDeliveredAfterTheDrain() {
        val pair = pair()
        pair.register()
        pair.fillClientQueue()

        val response = pair.server.connection.request(EchoRequest(text = "answer me"))
        pair.deliver(pair.server, pair.client)

        assertFalse(pair.client.connection.send(Notice(text = "refused")))
        assertIs<OverloadedException>(failureOf(pair.client.connection.request(EchoRequest(text = "refused"))))

        pair.settle()

        assertEquals(expected = "answer me", actual = response.value().text)
        assertTrue(pair.client.connection.send(Notice(text = "accepted again")))
    }

    @Test
    fun backlogCapClosesTheConnectionWithOneWarnAndFailsQueuedRequests() {
        val pair = pair()
        pair.register()
        val queued = pair.client.connection.request(EchoRequest(text = "queued"))
        pair.fillClientQueue()

        val warnings = captureWarnings {
            repeat(8) {
                pair.server.connection.request(EchoRequest(text = bigText))
                pair.deliver(pair.server, pair.client)
            }
        }

        assertIs<RequestNotSentException>(failureOf(queued))
        assertFalse(pair.client.connection.isOpen)
        assertEquals(expected = 1, actual = warnings.count { it.message.startsWith("outbound backlog over") })
    }

    @Test
    fun rejectedHandlerExecutorAnswersRequestsWithOverloadedAndDropsMessages() {
        val rejecting = AtomicBoolean(false)
        val executor = Executor { task ->
            if (rejecting.get()) throw RejectedExecutionException("handler executor is full") else task.run()
        }
        val pair = pair(serverHandlers = handlersWithNotices(), serverExecutor = executor)
        pair.register()
        rejecting.set(true)

        val request = pair.client.connection.request(EchoRequest(text = "rejected"))
        pair.settle()
        assertEquals(expected = ErrorCode.OVERLOADED, actual = assertIs<RemoteException>(failureOf(request)).code)

        val warnings = captureWarnings {
            repeat(3) { assertTrue(pair.client.connection.send(Notice(text = "dropped"))) }
            pair.settle()
        }

        assertTrue(pair.server.connection.isOpen)
        assertEquals(expected = 1, actual = warnings.count { it.message.contains("saturated") })
    }

    @Test
    fun unknownMessageTypesAreDroppedWithOneWarningPerConnection() {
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

        val warnings = captureWarnings {
            repeat(3) { assertTrue(pair.client.connection.send(Stray(text = "unknown"))) }
            pair.settle()
        }

        assertTrue(pair.server.connection.isOpen)
        assertEquals(expected = 1, actual = warnings.count { it.message.startsWith("dropping message of unknown type") })
    }

    @Test
    fun readingPausesWhileQueuedRequestsHoldTheInboundBudgetAndResumesAfterTheyFinish() {
        val queuing = AtomicBoolean(false)
        val handlerTasks = ConcurrentLinkedQueue<Runnable>()
        val pair = pair(
            serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture.completedFuture(EchoResponse(text = "answer")) }),
            serverExecutor = Executor { task -> if (queuing.get()) handlerTasks += task else task.run() },
        )
        pair.register()
        queuing.set(true)

        val answers = List(INBOUND_REQUESTS) {
            val answer = pair.client.connection.request(EchoRequest(text = bigText))
            pump(from = pair.client, to = pair.server)
            answer
        }
        assertFalse(pair.server.channel.config().isAutoRead)
        assertTrue(handlerTasks.size in 1 until INBOUND_REQUESTS)

        queuing.set(false)
        // Each finished task releases its bytes; the released budget wakes reading, and the rest of the requests arrive.
        repeat(INBOUND_REQUESTS) {
            generateSequence { handlerTasks.poll() }.forEach { it.run() }
            pair.server.channel.runPendingTasks()
            pump(from = pair.server, to = pair.client)
            pump(from = pair.client, to = pair.server)
        }
        for (answer in answers) assertEquals(expected = "answer", actual = answer.value().text)
    }

    @Test
    fun heldInboundBudgetKeepsTheServerOpenPastTheReadIdleTimeout() {
        val queuing = AtomicBoolean(false)
        val handlerTasks = ConcurrentLinkedQueue<Runnable>()
        val pair = pair(
            serverHandlers = acceptingHandlers(echo = RequestHandler { _, _ -> CompletableFuture.completedFuture(EchoResponse(text = "answer")) }),
            serverExecutor = Executor { task -> if (queuing.get()) handlerTasks += task else task.run() },
            serverSettings = testSettings(side = ConnectionSide.SERVER, readIdleTimeout = 1.seconds),
        )
        pair.register()
        queuing.set(true)
        repeat(INBOUND_REQUESTS) {
            pair.client.connection.request(EchoRequest(text = bigText))
            pump(from = pair.client, to = pair.server)
        }
        assertFalse(pair.server.channel.config().isAutoRead)

        // The silence is the server's own doing while the handlers hold the budget.
        advanceServer(pair, millis = 1500)
        assertTrue(pair.server.connection.isOpen)

        queuing.set(false)
        generateSequence { handlerTasks.poll() }.forEach { it.run() }
        pair.server.channel.runPendingTasks()
        advanceServer(pair, millis = 1500)
        assertFalse(pair.server.channel.isActive)
    }

    private fun advanceServer(pair: ConnectionPair, millis: Long) {
        pair.server.channel.advanceTimeBy(millis, TimeUnit.MILLISECONDS)
        pair.server.channel.runScheduledPendingTasks()
        pair.server.channel.runPendingTasks()
    }

    // Hands bytes over only while the receiver reads, as a socket would; the rest waits in the sender's outbound queue.
    private fun pump(from: TestPeer, to: TestPeer) {
        from.channel.runPendingTasks()
        while (to.channel.config().isAutoRead) {
            val bytes = from.channel.readOutbound<ByteBuf>() ?: return
            to.channel.pipeline().fireChannelRead(bytes)
        }
    }

    @Test
    fun requestQueuedWhenThePeerClosesFailsWithRequestNotSent() {
        val pair = pair()
        pair.register()
        val queued = pair.client.connection.request(EchoRequest(text = "never written"))

        pair.server.connection.close()
        // The GOAWAY reaches the client before its loop writes the queued request.
        pair.deliver(from = pair.server, to = pair.client)
        pair.client.channel.runPendingTasks()

        assertIs<RequestNotSentException>(failureOf(queued))
    }
}
