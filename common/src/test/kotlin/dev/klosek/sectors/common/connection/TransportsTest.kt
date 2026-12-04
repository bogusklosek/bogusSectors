package dev.klosek.sectors.common.connection

import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.channel.epoll.Epoll
import io.netty.channel.epoll.EpollServerSocketChannel
import io.netty.channel.epoll.EpollSocketChannel
import io.netty.channel.socket.nio.NioServerSocketChannel
import io.netty.channel.socket.nio.NioSocketChannel
import io.netty.channel.uring.IoUring
import io.netty.channel.uring.IoUringServerSocketChannel
import io.netty.channel.uring.IoUringSocketChannel
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals

class TransportsTest {
    @Test
    fun nioResolvesToNioChannels() {
        assertResolves(type = TransportType.NIO, serverChannelClass = NioServerSocketChannel::class.java, socketChannelClass = NioSocketChannel::class.java)
    }

    @Test
    fun autoResolvesToEpollWhenAvailable() {
        assumeTrue(Epoll.isAvailable())
        assertResolves(type = TransportType.AUTO, serverChannelClass = EpollServerSocketChannel::class.java, socketChannelClass = EpollSocketChannel::class.java)
    }

    @Test
    fun epollResolvesToEpollChannels() {
        assumeTrue(Epoll.isAvailable())
        assertResolves(type = TransportType.EPOLL, serverChannelClass = EpollServerSocketChannel::class.java, socketChannelClass = EpollSocketChannel::class.java)
    }

    @Test
    fun ioUringResolvesToIoUringChannels() {
        assumeTrue(IoUring.isAvailable())
        assertResolves(type = TransportType.IO_URING, serverChannelClass = IoUringServerSocketChannel::class.java, socketChannelClass = IoUringSocketChannel::class.java)
    }

    private fun assertResolves(type: TransportType, serverChannelClass: Class<*>, socketChannelClass: Class<*>) {
        val transport = type.resolve()
        assertEquals(expected = serverChannelClass, actual = transport.serverChannelClass)
        assertEquals(expected = socketChannelClass, actual = transport.socketChannelClass)
        // The factory must start a working event loop, not only exist.
        MultiThreadIoEventLoopGroup(1, transport.ioHandlerFactory)
            .shutdownGracefully(0, 5, TimeUnit.SECONDS)
            .awaitUninterruptibly()
    }
}
