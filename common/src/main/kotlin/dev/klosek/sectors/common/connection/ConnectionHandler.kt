package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.EnvelopeCodec
import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.FrameVisitor
import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.protocol.PROTOCOL_VERSION
import dev.klosek.sectors.common.protocol.PacketTypes
import io.netty.buffer.ByteBuf
import io.netty.channel.Channel
import io.netty.channel.ChannelFutureListener
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.handler.codec.DecoderException
import io.netty.util.collection.IntObjectHashMap
import java.io.IOException
import java.lang.System.Logger.Level
import java.net.SocketAddress
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration

private val log: System.Logger = System.getLogger(ConnectionHandler::class.java.name)

private const val TICK_MILLIS = 100L
private const val WRITE_BATCH_BYTES = 64 * 1024

internal class ConnectionHandler(
    private val settings: ConnectionSettings,
    internal val packets: PacketTypes,
    private val handlers: PacketHandlers,
    private val handlerExecutor: Executor,
    private val listener: ConnectionListener,
) : ChannelInboundHandlerAdapter(), FrameVisitor {
    private lateinit var ctx: ChannelHandlerContext
    private var connectionOrNull: Connection? = null

    private val open = AtomicBoolean(true)

    @Volatile
    private var aborted = false
    private val outbound = OutboundQueue()
    // Bytes of REQUEST and MESSAGE payloads held by handler tasks: the handler threads release them, the event loop admits them.
    private val inboundBytes = AtomicLong()
    private val maxBacklogBytes: Long =
        maxOf(a = 2L * settings.maxFrameBytes, b = settings.maxFrameBytes.toLong() + HIGH_WATERMARK_BYTES)
    private val requestTimeoutTicks = ticksIn(settings.requestTimeout)
    private val readIdleTicks = ticksIn(settings.readIdleTimeout)
    private val pingIntervalTicks = ticksIn(settings.pingInterval)
    private val registrationTicks = ticksIn(settings.registrationTimeout)
    internal val closedException: ConnectionClosedException by lazy {
        ConnectionClosedException("connection to ${peer()} is closed")
    }
    internal val notSentException: RequestNotSentException by lazy {
        RequestNotSentException("request to ${peer()} was not sent: the connection is closed")
    }
    private val drainTask = Runnable { drain() }
    private val closeTask = Runnable { ctx.close() }
    private val tickTask = Runnable { onTick() }
    private val updateAutoReadTask = Runnable { updateAutoRead() }

    private val pending = IntObjectHashMap<OutboundFrame.Request<*>>()
    private var lastRequestId = 0
    private var registering = false
    private var registered = false
    private var inboundSeen = false
    private var tick = 0L
    private var lastInboundTick = 0L
    private var lastPingTick = 0L
    private var tickFuture: ScheduledFuture<*>? = null

    @Volatile
    private var forcedCloseFuture: ScheduledFuture<*>? = null
    private var dropping = false
    private var unknownMessageLogged = false
    private var failureLogged = false
    private var closingFrameWritten = false
    private var batch: ByteBuf? = null

    @Volatile
    var pendingRequests: Int = 0
        private set

    val connection: Connection
        get() = checkNotNull(connectionOrNull) { "the connection exists once the handler is added to its pipeline" }

    internal val isOpen: Boolean
        get() = open.get()

    internal val maxFrameBytes: Int
        get() = settings.maxFrameBytes

    internal val remoteAddress: SocketAddress
        get() = checkNotNull(ctx.channel().remoteAddress()) { "the channel has no remote address" }

    internal fun peer(): String = ctx.channel().remoteAddress()?.toString() ?: "unconnected peer"

    override fun handlerAdded(ctx: ChannelHandlerContext) {
        this.ctx = ctx
        connectionOrNull = Connection(this)
    }

    override fun channelActive(ctx: ChannelHandlerContext) {
        tickFuture = ctx.executor().scheduleAtFixedRate(tickTask, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS)
        ctx.fireChannelActive()
    }

    override fun channelInactive(ctx: ChannelHandlerContext) {
        open.set(false)
        tickFuture?.cancel(false)
        forcedCloseFuture?.cancel(false)
        failPending()
        failQueued()
        notifyClosed(connection)
        ctx.fireChannelInactive()
    }

    override fun channelWritabilityChanged(ctx: ChannelHandlerContext) {
        if (settings.side == ConnectionSide.SERVER) updateAutoRead()
        ctx.fireChannelWritabilityChanged()
    }

    // Event loop only: one place sets autoRead, so the budget and the server's writability never overwrite each other.
    private fun updateAutoRead() {
        val budgetFree = inboundBytes.get() < maxBacklogBytes
        ctx.channel().config().isAutoRead =
            if (settings.side == ConnectionSide.SERVER) ctx.channel().isWritable && budgetFree else budgetFree
    }

    private fun admitInbound(bytes: Int) {
        if (inboundBytes.addAndGet(bytes.toLong()) >= maxBacklogBytes) updateAutoRead()
    }

    // Any thread: the release that frees the budget wakes reading on the event loop.
    private fun releaseInbound(bytes: Int) {
        val remaining = inboundBytes.addAndGet(-bytes.toLong())
        if (remaining < maxBacklogBytes && remaining + bytes >= maxBacklogBytes) {
            try {
                ctx.executor().execute(updateAutoReadTask)
            } catch (rejected: RejectedExecutionException) {
                // A loop that rejects tasks is shutting down and closes its channels itself.
            }
        }
    }

    // The bytes are released when the task returns, not when its future completes, so a slow future cannot stall reading.
    private fun executeHoldingInbound(bytes: Int, task: () -> Unit): Boolean {
        admitInbound(bytes)
        return try {
            handlerExecutor.execute {
                try {
                    task()
                } finally {
                    releaseInbound(bytes)
                }
            }
            true
        } catch (rejected: RejectedExecutionException) {
            releaseInbound(bytes)
            false
        }
    }

    override fun exceptionCaught(ctx: ChannelHandlerContext, cause: Throwable) {
        if (!failureLogged) {
            failureLogged = true
            logFailure(cause)
        }
        closeWithoutReply()
    }

    internal fun hasCapacity(): Boolean = ctx.channel().isWritable && outbound.queuedBytes.get() < HIGH_WATERMARK_BYTES

    // Any thread: a frame over the backlog cap closes the connection and fails the queue.
    internal fun enqueue(frame: OutboundFrame) {
        outbound.offer(frame)
        val channel = ctx.channel()
        val backlog = outbound.queuedBytes.get() + (channel.unsafe().outboundBuffer()?.totalPendingWriteBytes() ?: 0L)
        val tripped = backlog > maxBacklogBytes && open.compareAndSet(true, false)
        if (tripped) {
            aborted = true
            log.log(Level.WARNING, "outbound backlog over $maxBacklogBytes bytes, closing ${peer()}")
            closeOnLoop()
        }
        if (tripped || !channel.isActive) {
            failQueued()
            return
        }
        if (outbound.drainScheduled.compareAndSet(false, true)) {
            try {
                ctx.executor().execute(drainTask)
            } catch (rejected: RejectedExecutionException) {
                failQueued()
            }
        }
    }

    // Any thread: the GOAWAY closes the channel after it is flushed; without an active channel it just closes.
    internal fun closeGracefully(reason: GoAwayReason) {
        if (!open.compareAndSet(true, false)) return
        if (ctx.channel().isActive) {
            enqueue(OutboundFrame.GoAway.of(reason))
            forcedCloseFuture = scheduleForcedClose()
        } else {
            ctx.channel().close()
        }
    }

    // A peer that stopped reading never flushes the GOAWAY, so the close is forced after the request timeout.
    private fun scheduleForcedClose(): ScheduledFuture<*>? = try {
        ctx.executor().schedule(closeTask, settings.requestTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
    } catch (rejected: RejectedExecutionException) {
        // A loop that rejects tasks is shutting down and closes its channels itself.
        null
    }

    private fun notifyClosed(closed: Connection) {
        try {
            handlerExecutor.execute { listener.onClosed(closed) }
        } catch (rejected: RejectedExecutionException) {
            // The handler executor also rejects when full: retry on the loop so the listener is not lost.
            retryNotifyClosed(closed)
        }
    }

    private fun retryNotifyClosed(closed: Connection) {
        try {
            ctx.executor().schedule(Runnable { notifyClosed(closed) }, TICK_MILLIS, TimeUnit.MILLISECONDS)
        } catch (rejected: RejectedExecutionException) {
            log.log(Level.DEBUG, "close listener skipped for ${peer()}: event loop is shut down")
        }
    }

    private fun failPending() {
        for (entry in pending.entries()) entry.value().fail(closedException)
        pending.clear()
        pendingRequests = 0
    }

    // Runs from any thread: it touches only the queue and the futures, never the event loop state.
    private fun failQueued() {
        while (outbound.tryAcquireConsumer()) {
            try {
                while (true) discard(outbound.poll() ?: break)
            } finally {
                outbound.releaseConsumer()
            }
            if (outbound.isEmpty()) return
        }
    }

    private fun discard(frame: OutboundFrame) {
        if (frame is OutboundFrame.Request<*>) frame.fail(notSentException)
        outbound.consumed(frame)
    }

    private fun drain() {
        outbound.drainScheduled.set(false)
        while (outbound.tryAcquireConsumer()) {
            try {
                writeQueued()
            } finally {
                outbound.releaseConsumer()
            }
            if (outbound.isEmpty()) return
        }
    }

    private fun writeQueued() {
        var closeAfterFlush = false
        try {
            while (true) {
                val frame = outbound.poll() ?: break
                if (!ctx.channel().isActive || aborted || closingFrameWritten) {
                    discard(frame)
                    continue
                }
                if (writeFrame(out = bufferFor(frame.frameBytes), frame = frame)) {
                    open.set(false)
                    closingFrameWritten = true
                    closeAfterFlush = true
                }
                outbound.consumed(frame)
            }
            val last = batch
            batch = null
            if (last != null) {
                if (closeAfterFlush) {
                    ctx.writeAndFlush(last).addListener(ChannelFutureListener.CLOSE)
                } else {
                    // A failed void-promise write reaches exceptionCaught, which logs and closes the connection.
                    ctx.writeAndFlush(last, ctx.voidPromise())
                }
            }
        } catch (failure: Throwable) {
            batch?.release()
            batch = null
            throw failure
        }
    }

    private fun bufferFor(frameBytes: Int): ByteBuf {
        val current = batch
        if (current != null && current.writableBytes() >= frameBytes) return current
        if (current != null) ctx.write(current, ctx.voidPromise())
        val queued = outbound.queuedBytes.get()
        val size = maxOf(a = frameBytes.toLong(), b = minOf(a = WRITE_BATCH_BYTES.toLong(), b = queued)).toInt()
        return ctx.alloc().ioBuffer(size).also { batch = it }
    }

    // True when the frame must be followed by a close.
    private fun writeFrame(out: ByteBuf, frame: OutboundFrame): Boolean = when (frame) {
        is OutboundFrame.Request<*> -> {
            writeRequest(out = out, frame = frame)
            false
        }
        is OutboundFrame.Response -> {
            if (frame.registration == true) registered = true
            EnvelopeCodec.writeResponse(out = out, requestId = frame.requestId, payload = frame.payload)
            frame.registration == false
        }
        is OutboundFrame.Error -> {
            EnvelopeCodec.writeError(out = out, requestId = frame.requestId, code = frame.code, message = frame.message)
            frame.closesConnection
        }
        is OutboundFrame.Message -> {
            EnvelopeCodec.writeMessage(out = out, typeId = frame.typeId, payload = frame.payload)
            false
        }
        OutboundFrame.Ping -> {
            EnvelopeCodec.writePing(out)
            false
        }
        OutboundFrame.Pong -> {
            EnvelopeCodec.writePong(out)
            false
        }
        is OutboundFrame.GoAway -> {
            EnvelopeCodec.writeGoAway(out = out, reason = frame.reason)
            true
        }
    }

    private fun writeRequest(out: ByteBuf, frame: OutboundFrame.Request<*>) {
        val requestId = nextRequestId()
        frame.requestId = requestId
        frame.deadlineTick = tick + requestTimeoutTicks + 1
        pending.put(requestId, frame)
        pendingRequests = pending.size
        if (frame.isRegister) {
            EnvelopeCodec.writeRegister(
                out = out,
                version = PROTOCOL_VERSION,
                requestId = requestId,
                typeId = frame.typeId,
                payload = frame.payload,
            )
        } else {
            EnvelopeCodec.writeRequest(out = out, requestId = requestId, typeId = frame.typeId, payload = frame.payload)
        }
    }

    private fun nextRequestId(): Int {
        do {
            lastRequestId++
        } while (pending.containsKey(lastRequestId))
        return lastRequestId
    }

    // Closing inside a read would release the buffer the frame decoder is still parsing.
    private fun closeWithoutReply() {
        aborted = true
        open.set(false)
        closeOnLoop()
    }

    private fun closeOnLoop() {
        try {
            ctx.executor().execute(closeTask)
        } catch (rejected: RejectedExecutionException) {
            // A loop that rejects tasks is shutting down and closes its channels itself.
        }
    }

    private fun protocolViolation(reason: String) {
        log.log(Level.WARNING, "protocol violation from ${peer()}: $reason")
        closeWithoutReply()
    }

    private fun onTick() {
        tick++
        failTimedOutRequests()
        if (!open.get()) return
        checkLiveness()
        if (!open.get()) return
        if (settings.side == ConnectionSide.CLIENT && tick - lastPingTick >= pingIntervalTicks) {
            lastPingTick = tick
            enqueue(OutboundFrame.Ping)
        }
        if (settings.side == ConnectionSide.SERVER && !registered && tick > registrationTicks) {
            log.log(Level.WARNING, "no REGISTER from ${peer()} within ${settings.registrationTimeout}, closing")
            closeWithoutReply()
        }
    }

    private fun failTimedOutRequests() {
        val entries = pending.entries().iterator()
        while (entries.hasNext()) {
            val request = entries.next().value()
            if (request.deadlineTick <= tick) {
                entries.remove()
                request.fail(RequestTimeoutException("request ${request.requestId} timed out after ${settings.requestTimeout}"))
            }
        }
        pendingRequests = pending.size
    }

    private fun checkLiveness() {
        // Reading is paused while the handlers hold the budget, so the silence is ours, not the peer's.
        if (inboundSeen || inboundBytes.get() >= maxBacklogBytes) {
            lastInboundTick = tick
            inboundSeen = false
        } else if (tick - lastInboundTick > readIdleTicks) {
            log.log(Level.WARNING, "no data from ${peer()} for ${settings.readIdleTimeout}, closing")
            closeWithoutReply()
        }
    }

    private fun logFailure(cause: Throwable) {
        when (cause) {
            is DecoderException -> log.log(Level.WARNING, "protocol violation from ${peer()}: ${cause.message}")
            is IOException -> log.log(Level.DEBUG, "connection to ${peer()} failed: ${cause.message}")
            else -> log.log(Level.WARNING, "connection to ${peer()} failed", cause)
        }
    }

    override fun onRegister(version: Int, requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        inboundSeen = true
        if (!open.get()) return
        if (settings.side == ConnectionSide.CLIENT) {
            protocolViolation("REGISTER sent to a client")
            return
        }
        if (registered || registering) {
            protocolViolation("second REGISTER")
            return
        }
        // Set before the checks so that a second REGISTER in the same read is a violation, not a second answer.
        registering = true
        if (version != PROTOCOL_VERSION) {
            enqueue(
                errorFrame(
                    requestId = requestId,
                    code = ErrorCode.VERSION_MISMATCH,
                    message = "expected protocol version $PROTOCOL_VERSION, got $version",
                    closesConnection = true,
                ),
            )
            return
        }
        val binding = handlers.requestBinding(typeId)
        if (binding == null || !binding.isRegistration) {
            enqueue(errorFrame(requestId = requestId, code = ErrorCode.UNKNOWN_TYPE, message = "unknown registration type", closesConnection = true))
            return
        }
        serveRequest(
            binding = binding,
            requestId = requestId,
            payload = copyPayload(frame = frame, index = payloadIndex, length = payloadLength),
            closesOnError = true,
        )
    }

    override fun onRequest(requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        inboundSeen = true
        if (!open.get()) return
        if (settings.side == ConnectionSide.SERVER && !registered) {
            protocolViolation("REQUEST before REGISTER")
            return
        }
        val binding = handlers.requestBinding(typeId)
        if (binding == null || binding.isRegistration) {
            enqueue(errorFrame(requestId = requestId, code = ErrorCode.UNKNOWN_TYPE, message = "unknown request type", closesConnection = false))
            return
        }
        serveRequest(
            binding = binding,
            requestId = requestId,
            payload = copyPayload(frame = frame, index = payloadIndex, length = payloadLength),
            closesOnError = false,
        )
    }

    private fun serveRequest(binding: RequestBinding<*, *>, requestId: Int, payload: ByteArray, closesOnError: Boolean) {
        val target = connection
        val accepted = executeHoldingInbound(payload.size) {
            serve(binding = binding, requestId = requestId, payload = payload, target = target, closesOnError = closesOnError)
        }
        if (!accepted) {
            enqueue(errorFrame(requestId = requestId, code = ErrorCode.OVERLOADED, message = "handler executor is saturated", closesConnection = closesOnError))
        }
    }

    // A future that has already succeeded is answered inline, with no extra stage.
    private fun <Res : Any> serve(
        binding: RequestBinding<*, Res>,
        requestId: Int,
        payload: ByteArray,
        target: Connection,
        closesOnError: Boolean,
    ) {
        val pending = binding.handle(payload = payload, connection = target)
        if (pending.state() == Future.State.SUCCESS) {
            enqueue(replyFor(binding = binding, requestId = requestId, value = pending.resultNow(), closesOnError = closesOnError))
        } else {
            pending.whenComplete { value, failure ->
                val frame = if (failure == null) {
                    replyFor(binding = binding, requestId = requestId, value = value, closesOnError = closesOnError)
                } else {
                    replyFrame(requestId = requestId, reply = null, failure = failure, closesOnError = closesOnError)
                }
                enqueue(frame)
            }
        }
    }

    // An encoding failure is a handler failure, the same as a failed future.
    private fun <Res : Any> replyFor(
        binding: RequestBinding<*, Res>,
        requestId: Int,
        value: Res,
        closesOnError: Boolean,
    ): OutboundFrame {
        val response = try {
            binding.responseOf(requestId = requestId, value = value)
        } catch (failure: Throwable) {
            return replyFrame(requestId = requestId, reply = null, failure = failure, closesOnError = closesOnError)
        }
        return replyFrame(requestId = requestId, reply = response, failure = null, closesOnError = closesOnError)
    }

    private fun replyFrame(
        requestId: Int,
        reply: OutboundFrame.Response?,
        failure: Throwable?,
        closesOnError: Boolean,
    ): OutboundFrame {
        val cause = failure?.let { if (it is CompletionException) it.cause ?: it else it }
        return when {
            cause is MalformedPayloadException -> errorFrame(
                requestId = requestId,
                code = ErrorCode.MALFORMED_PAYLOAD,
                message = "malformed payload",
                closesConnection = closesOnError,
            )
            cause != null -> errorFrame(
                requestId = requestId,
                code = ErrorCode.HANDLER_FAILED,
                message = cause.message ?: cause.javaClass.name,
                closesConnection = closesOnError,
            )
            reply == null -> errorFrame(
                requestId = requestId,
                code = ErrorCode.HANDLER_FAILED,
                message = "handler returned no response",
                closesConnection = closesOnError,
            )
            !reply.fits(settings.maxFrameBytes) -> errorFrame(
                requestId = requestId,
                code = ErrorCode.HANDLER_FAILED,
                message = "response exceeds the frame limit",
                closesConnection = closesOnError,
            )
            else -> reply
        }
    }

    override fun onMessage(typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        inboundSeen = true
        if (!open.get()) return
        if (settings.side == ConnectionSide.SERVER && !registered) {
            protocolViolation("MESSAGE before REGISTER")
            return
        }
        val binding = handlers.messageBinding(typeId)
        if (binding == null) {
            if (!unknownMessageLogged) {
                unknownMessageLogged = true
                log.log(Level.WARNING, "dropping message of unknown type $typeId from ${peer()}")
            }
            return
        }
        deliverMessage(binding, copyPayload(frame = frame, index = payloadIndex, length = payloadLength))
    }

    private fun deliverMessage(binding: MessageBinding<*>, payload: ByteArray) {
        val target = connection
        val accepted = executeHoldingInbound(payload.size) {
            try {
                binding.deliver(payload, target)
            } catch (failure: Exception) {
                log.log(Level.WARNING, "message handler failed for ${peer()}", failure)
            }
        }
        if (!accepted) {
            if (!dropping) {
                dropping = true
                log.log(Level.WARNING, "dropping messages from ${peer()}: handler executor is saturated")
            }
            return
        }
        dropping = false
    }

    override fun onResponse(requestId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        inboundSeen = true
        if (aborted) return
        val request = pending.remove(requestId) ?: return
        pendingRequests = pending.size
        request.complete(copyPayload(frame = frame, index = payloadIndex, length = payloadLength))
    }

    override fun onError(requestId: Int, code: ErrorCode, message: String) {
        inboundSeen = true
        if (aborted) return
        val request = pending.remove(requestId) ?: return
        pendingRequests = pending.size
        request.fail(RemoteException(code, message))
    }

    override fun onPing() {
        inboundSeen = true
        if (!open.get()) return
        enqueue(OutboundFrame.Pong)
    }

    override fun onPong() {
        inboundSeen = true
    }

    override fun onGoAway(reason: GoAwayReason) {
        inboundSeen = true
        if (!open.get()) return
        connection.receivedGoAway = reason
        closeWithoutReply()
    }

    private fun errorFrame(
        requestId: Int,
        code: ErrorCode,
        message: String,
        closesConnection: Boolean,
    ): OutboundFrame.Error = OutboundFrame.Error(
        requestId = requestId,
        code = code,
        message = message,
        closesConnection = closesConnection,
    )

    // readBytes reuses Netty's cached NIO buffer; getBytes duplicates it per call without Unsafe (JDK 25 default).
    private fun copyPayload(frame: ByteBuf, index: Int, length: Int): ByteArray {
        val savedReaderIndex = frame.readerIndex()
        frame.readerIndex(index)
        try {
            return ByteArray(length).also { frame.readBytes(it) }
        } finally {
            frame.readerIndex(savedReaderIndex)
        }
    }
}

private fun ticksIn(duration: Duration): Long = (duration.inWholeMilliseconds + TICK_MILLIS - 1) / TICK_MILLIS
