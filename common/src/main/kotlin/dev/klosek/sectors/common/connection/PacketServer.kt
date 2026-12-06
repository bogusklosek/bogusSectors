package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.protocol.PacketTypes
import io.netty.bootstrap.ServerBootstrap
import io.netty.buffer.PooledByteBufAllocator
import io.netty.channel.Channel
import io.netty.channel.ChannelFutureListener
import io.netty.channel.ChannelInitializer
import io.netty.channel.ChannelOption
import io.netty.channel.EventLoopGroup
import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.channel.group.DefaultChannelGroup
import io.netty.handler.ssl.SslContext
import io.netty.util.concurrent.DefaultThreadFactory
import io.netty.util.concurrent.Future
import io.netty.util.concurrent.GenericFutureListener
import java.net.InetSocketAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val IO_THREAD_NAME = "sectors-server-io"
private const val HANDLER_THREAD_NAME = "sectors-server-handler"
private const val LOOP_SHUTDOWN_TIMEOUT_MILLIS = 1_000L

class PacketServer(
    private val settings: PacketServerSettings,
    private val packets: PacketTypes,
    private val handlers: PacketHandlers,
    private val listener: ConnectionListener,
) {
    private val closed = CompletableFuture<Void>()
    private val released = AtomicBoolean(false)

    // Guarded by this: start() and close() run on the caller's thread, never on an event loop.
    private var started = false
    private var running: Running? = null

    @Volatile
    private var boundPort = -1

    val port: Int
        get() {
            check(boundPort >= 0) { "start() has not completed" }
            return boundPort
        }

    /** Call from an application thread, never from an event loop. */
    @Synchronized
    fun start(): CompletableFuture<Void> {
        check(!started) { "start() runs once, and not after close()" }
        started = true
        val sslContext = settings.tls.serverContext(settings.sslProvider)
        val transport = settings.transport.resolve()
        val eventLoops = MultiThreadIoEventLoopGroup(
            settings.ioThreads,
            DefaultThreadFactory(IO_THREAD_NAME, true),
            transport.ioHandlerFactory,
        )
        val handlerExecutor = HandlerExecutor(
            threads = settings.handlerThreads,
            queueCapacity = settings.handlerQueueCapacity,
            threadNamePrefix = HANDLER_THREAD_NAME,
        )
        val connections = DefaultChannelGroup(eventLoops.next())
        val bound = ServerBootstrap()
            .group(eventLoops)
            .channel(transport.serverChannelClass)
            .childOption(ChannelOption.TCP_NODELAY, true)
            // The adaptive default allocates a ByteBuffer view on every TLS wrap/unwrap.
            .childOption(ChannelOption.ALLOCATOR, PooledByteBufAllocator.DEFAULT)
            .childOption(ChannelOption.WRITE_BUFFER_WATER_MARK, WRITE_BUFFER_WATER_MARK)
            .childHandler(connectionInitializer(sslContext, handlerExecutor, connections))
            .bind(settings.bindAddress, settings.port)
        val parts = Running(
            acceptor = bound.channel(),
            connections = connections,
            eventLoops = eventLoops,
            handlerExecutor = handlerExecutor,
        )
        running = parts
        val result = CompletableFuture<Void>()
        bound.addListener(
            ChannelFutureListener { future ->
                if (future.isSuccess) {
                    boundPort = (future.channel().localAddress() as InetSocketAddress).port
                    result.complete(null)
                } else {
                    releaseResources(parts)
                    result.completeExceptionally(future.cause())
                }
            },
        )
        return result
    }

    /** Call from an application thread, never from an event loop. */
    @Synchronized
    fun close(): CompletableFuture<Void> {
        started = true
        val parts = running
        if (parts == null) closed.complete(null) else releaseResources(parts)
        return closed
    }

    private fun connectionInitializer(
        sslContext: SslContext,
        handlerExecutor: HandlerExecutor,
        connections: DefaultChannelGroup,
    ): ChannelInitializer<Channel> = object : ChannelInitializer<Channel>() {
        override fun initChannel(channel: Channel) {
            val sslHandler = sslContext.newHandler(channel.alloc())
            sslHandler.setHandshakeTimeout(settings.handshakeTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            channel.installConnection(
                sslHandler = sslHandler,
                settings = ConnectionSettings(
                    side = ConnectionSide.SERVER,
                    maxFrameBytes = settings.maxFrameBytes,
                    requestTimeout = settings.requestTimeout,
                    readIdleTimeout = settings.readIdleTimeout,
                    // The server never pings, so pingInterval is unused on this side.
                    pingInterval = settings.readIdleTimeout,
                    registrationTimeout = settings.registrationTimeout,
                ),
                packets = packets,
                handlers = handlers,
                handlerExecutor = handlerExecutor,
                listener = listener,
            )
            connections.add(channel)
        }
    }

    // Runs on any thread and never waits: each step starts when the previous one has finished.
    private fun releaseResources(parts: Running): CompletableFuture<Void> {
        if (!released.compareAndSet(false, true)) return closed
        parts.acceptor.close().addListener(
            ChannelFutureListener {
                parts.connections.forEach { channel ->
                    channel.pipeline().get(ConnectionHandler::class.java)?.connection?.close(GoAwayReason.SHUTDOWN)
                }
                parts.connections.newCloseFuture().onDone {
                    parts.eventLoops.shutdownGracefully(0, LOOP_SHUTDOWN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                    parts.eventLoops.terminationFuture().onDone { parts.handlerExecutor.shutdownWithin(HANDLER_SHUTDOWN_TIMEOUT_MILLIS) }
                }
            },
        )
        parts.handlerExecutor.termination.whenComplete { _, _ -> closed.complete(null) }
        return closed
    }

    private class Running(
        val acceptor: Channel,
        val connections: DefaultChannelGroup,
        val eventLoops: EventLoopGroup,
        val handlerExecutor: HandlerExecutor,
    )
}

private fun <V> Future<V>.onDone(action: () -> Unit) {
    addListener(GenericFutureListener<Future<V>> { action() })
}
