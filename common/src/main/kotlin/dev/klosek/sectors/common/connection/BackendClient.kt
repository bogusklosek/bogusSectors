package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.RegistrationResponse
import dev.klosek.sectors.common.protocol.Request
import io.netty.bootstrap.Bootstrap
import io.netty.buffer.PooledByteBufAllocator
import io.netty.channel.Channel
import io.netty.channel.ChannelFutureListener
import io.netty.channel.ChannelInitializer
import io.netty.channel.ChannelOption
import io.netty.channel.EventLoop
import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.resolver.NoopAddressResolverGroup
import io.netty.util.concurrent.DefaultThreadFactory
import io.netty.util.concurrent.Future
import io.netty.util.concurrent.GenericFutureListener
import java.lang.System.Logger.Level
import java.net.InetSocketAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private val log: System.Logger = System.getLogger(BackendClient::class.java.name)

private const val IO_THREAD_NAME = "sectors-client-io"
private const val HANDLER_THREAD_NAME = "sectors-client-handler"
private const val CLIENT_HANDLER_QUEUE_CAPACITY = 1024
private const val LOOP_SHUTDOWN_TIMEOUT_MILLIS = 1_000L

/**
 * Keeps one registered connection to a backend and reconnects with backoff.
 * request() completes on the client's I/O thread, as Connection.request does: continue with an *Async variant.
 * Every state transition runs on that thread; state and reconnects may be read from any thread.
 */
class BackendClient(
    private val settings: BackendClientSettings,
    private val packets: PacketTypes,
    private val handlers: PacketHandlers,
    private val registration: Request<out RegistrationResponse>,
) {
    private val sslContext = settings.tls.clientContext(settings.sslProvider)
    private val transport = settings.transport.resolve()
    private val backoff = Backoff(min = settings.reconnectMinDelay, max = settings.reconnectMaxDelay)
    private val group = MultiThreadIoEventLoopGroup(1, DefaultThreadFactory(IO_THREAD_NAME, true), transport.ioHandlerFactory)
    private val loop: EventLoop = group.next()
    private val handlerExecutor = HandlerExecutor(
        threads = settings.handlerThreads,
        queueCapacity = CLIENT_HANDLER_QUEUE_CAPACITY,
        threadNamePrefix = HANDLER_THREAD_NAME,
    )
    private val target = "${settings.host}:${settings.port}"
    private val startClaimed = AtomicBoolean(false)
    private val shutdownRequested = AtomicBoolean(false)
    private val closed = CompletableFuture<Void>()

    // Event loop only. current is the channel being dialed, and null once that channel has closed.
    private var current: Channel? = null
    private var scheduledReconnect: ScheduledFuture<*>? = null
    private var pendingFailure: Throwable? = null
    private var outageLogged = false

    @Volatile
    var state: ClientState = ClientState.IDLE
        private set

    @Volatile
    var reconnects: Long = 0L
        private set

    @Volatile
    private var registeredConnection: Connection? = null

    fun start() {
        check(startClaimed.compareAndSet(false, true)) { "start() runs once, and not after close()" }
        loop.execute {
            if (state == ClientState.IDLE) connect()
        }
    }

    fun <R : Any> request(request: Request<R>): CompletableFuture<R> {
        val connection = registeredConnection
            ?: return CompletableFuture.failedFuture(RequestNotSentException("the client is not registered with $target"))
        return connection.request(request)
    }

    fun send(message: Message): Boolean = registeredConnection?.send(message) == true

    fun close(): CompletableFuture<Void> {
        startClaimed.set(true)
        if (shutdownRequested.compareAndSet(false, true)) loop.execute { shutDown() }
        return closed
    }

    private fun connect() {
        state = ClientState.CONNECTING
        resolveOffLoop()
    }

    // The lookup blocks, so it runs on a handler thread, which holds no connection yet; the dial then returns to the loop.
    private fun resolveOffLoop() {
        try {
            handlerExecutor.execute {
                val address = InetSocketAddress(settings.host, settings.port)
                try {
                    loop.execute { if (state == ClientState.CONNECTING) dial(address) }
                } catch (rejected: RejectedExecutionException) {
                    // The loop is shutting down, so close() has already run.
                }
            }
        } catch (rejected: RejectedExecutionException) {
            reportFailure(rejected)
            scheduleReconnect()
        }
    }

    private fun dial(address: InetSocketAddress) {
        val future = newBootstrap().connect(address)
        val channel = future.channel()
        current = channel
        channel.closeFuture().addListener(ChannelFutureListener { onChannelClosed(channel) })
        future.addListener(ChannelFutureListener {
            if (!it.isSuccess && isLive(channel)) failChannel(channel, it.cause())
        })
    }

    private fun newBootstrap(): Bootstrap = Bootstrap()
        .group(group)
        .channel(transport.socketChannelClass)
        // The address arrives resolved: a lookup here would block the event loop.
        .resolver(NoopAddressResolverGroup.INSTANCE)
        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, settings.connectTimeout.inWholeMilliseconds.toInt())
        .option(ChannelOption.TCP_NODELAY, true)
        // The adaptive default allocates a ByteBuffer view on every TLS wrap/unwrap.
        .option(ChannelOption.ALLOCATOR, PooledByteBufAllocator.DEFAULT)
        .option(ChannelOption.WRITE_BUFFER_WATER_MARK, WRITE_BUFFER_WATER_MARK)
        .handler(object : ChannelInitializer<Channel>() {
            override fun initChannel(channel: Channel) {
                val sslHandler = sslContext.newHandler(channel.alloc(), settings.host, settings.port)
                sslHandler.setHandshakeTimeout(settings.handshakeTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                channel.installConnection(
                    sslHandler = sslHandler,
                    settings = ConnectionSettings(
                        side = ConnectionSide.CLIENT,
                        maxFrameBytes = settings.maxFrameBytes,
                        requestTimeout = settings.requestTimeout,
                        readIdleTimeout = settings.readIdleTimeout,
                        pingInterval = settings.pingInterval,
                        // The client never enforces registrationTimeout: the REGISTER request's requestTimeout bounds REGISTERING.
                        registrationTimeout = settings.requestTimeout,
                    ),
                    packets = packets,
                    handlers = handlers,
                    handlerExecutor = handlerExecutor,
                    listener = ConnectionListener { },
                )
                sslHandler.handshakeFuture().addListener(GenericFutureListener<Future<Channel>> { onHandshake(channel, it) })
            }
        })

    private fun onHandshake(channel: Channel, handshake: Future<Channel>) {
        if (!isLive(channel)) return
        if (!handshake.isSuccess) {
            failChannel(channel, handshake.cause())
            return
        }
        state = ClientState.REGISTERING
        val connection = checkNotNull(connectionOf(channel)) { "the TLS handshake finished on a channel without its connection handler" }
        connection.register(registration).whenComplete { response, failure ->
            onRegistered(channel = channel, connection = connection, response = response, failure = failure)
        }
    }

    private fun onRegistered(channel: Channel, connection: Connection, response: RegistrationResponse?, failure: Throwable?) {
        if (!isLive(channel)) return
        when {
            failure is RemoteException && failure.code == ErrorCode.VERSION_MISMATCH ->
                terminate("$target speaks another protocol version, the client is closed: ${failure.message}")
            failure != null -> failChannel(channel, failure)
            response?.accepted == true -> {
                state = ClientState.REGISTERED
                registeredConnection = connection
                backoff.reset()
                outageLogged = false
                log.log(Level.INFO, "registered with $target")
            }
            else -> terminate("$target refused the registration, the client is closed")
        }
    }

    private fun onChannelClosed(channel: Channel) {
        if (channel !== current) return
        current = null
        registeredConnection = null
        if (state == ClientState.CLOSED) return
        if (connectionOf(channel)?.receivedGoAway == GoAwayReason.REPLACED) {
            terminate("$target replaced this client's session: another process uses the same id, the client is closed")
            return
        }
        reportFailure(pendingFailure ?: ConnectionClosedException("the connection to $target was closed"))
        pendingFailure = null
        scheduleReconnect()
    }

    // The close listener runs synchronously inside channel.close(), so the cause must be set before it.
    private fun failChannel(channel: Channel, cause: Throwable) {
        pendingFailure = cause
        channel.close()
    }

    private fun reportFailure(cause: Throwable) {
        if (outageLogged) {
            log.log(Level.DEBUG, "reconnect to $target failed: ${cause.message}")
        } else {
            outageLogged = true
            log.log(Level.WARNING, "connection to $target failed", cause)
        }
    }

    private fun scheduleReconnect() {
        state = ClientState.BACKOFF
        scheduledReconnect = loop.schedule(Runnable { reconnect() }, backoff.nextDelayMillis(), TimeUnit.MILLISECONDS)
    }

    private fun reconnect() {
        reconnects++
        connect()
    }

    private fun terminate(message: String) {
        log.log(Level.ERROR, message)
        state = ClientState.CLOSED
        if (shutdownRequested.compareAndSet(false, true)) shutDown()
    }

    // Runs once: close() and terminate() share shutdownRequested, so only one of them gets here.
    private fun shutDown() {
        state = ClientState.CLOSED
        registeredConnection = null
        scheduledReconnect?.cancel(false)
        val channel = current
        if (channel == null) {
            shutDownGroup()
            return
        }
        val connection = connectionOf(channel)
        if (connection == null) channel.close() else connection.close(GoAwayReason.SHUTDOWN)
        channel.closeFuture().addListener(ChannelFutureListener { shutDownGroup() })
    }

    private fun shutDownGroup() {
        group.shutdownGracefully(0, LOOP_SHUTDOWN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        group.terminationFuture().onDone { handlerExecutor.shutdownWithin(HANDLER_SHUTDOWN_TIMEOUT_MILLIS) }
        handlerExecutor.termination.whenComplete { _, _ -> closed.complete(null) }
    }

    private fun isLive(channel: Channel): Boolean = channel === current && state != ClientState.CLOSED

    private fun connectionOf(channel: Channel): Connection? = channel.pipeline().get(ConnectionHandler::class.java)?.connection
}

private fun <V> Future<V>.onDone(action: () -> Unit) {
    addListener(GenericFutureListener<Future<V>> { action() })
}
