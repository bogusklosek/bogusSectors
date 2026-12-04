package dev.klosek.sectors.common.connection

import io.netty.channel.Channel
import io.netty.channel.IoHandlerFactory
import io.netty.channel.ServerChannel
import io.netty.channel.epoll.Epoll
import io.netty.channel.epoll.EpollIoHandler
import io.netty.channel.epoll.EpollServerSocketChannel
import io.netty.channel.epoll.EpollSocketChannel
import io.netty.channel.nio.NioIoHandler
import io.netty.channel.socket.nio.NioServerSocketChannel
import io.netty.channel.socket.nio.NioSocketChannel
import io.netty.channel.uring.IoUring
import io.netty.channel.uring.IoUringIoHandler
import io.netty.channel.uring.IoUringServerSocketChannel
import io.netty.channel.uring.IoUringSocketChannel

internal class Transport(
    val ioHandlerFactory: IoHandlerFactory,
    val serverChannelClass: Class<out ServerChannel>,
    val socketChannelClass: Class<out Channel>,
)

// io_uring classes are referenced only inside ioUringTransport(), so AUTO never loads them (Paper ships no io_uring).
internal fun TransportType.resolve(): Transport =
    when (this) {
        TransportType.AUTO -> if (Epoll.isAvailable()) TransportType.EPOLL.resolve() else TransportType.NIO.resolve()
        TransportType.NIO -> nioTransport()
        TransportType.EPOLL -> epollTransport()
        TransportType.IO_URING -> ioUringTransport()
    }

private fun nioTransport(): Transport =
    Transport(
        ioHandlerFactory = NioIoHandler.newFactory(),
        serverChannelClass = NioServerSocketChannel::class.java,
        socketChannelClass = NioSocketChannel::class.java,
    )

private fun epollTransport(): Transport {
    require(Epoll.isAvailable()) { "EPOLL transport is unavailable: ${Epoll.unavailabilityCause()}" }
    return Transport(
        ioHandlerFactory = EpollIoHandler.newFactory(),
        serverChannelClass = EpollServerSocketChannel::class.java,
        socketChannelClass = EpollSocketChannel::class.java,
    )
}

private fun ioUringTransport(): Transport {
    require(IoUring.isAvailable()) { "IO_URING transport is unavailable: ${IoUring.unavailabilityCause()}" }
    return Transport(
        ioHandlerFactory = IoUringIoHandler.newFactory(),
        serverChannelClass = IoUringServerSocketChannel::class.java,
        socketChannelClass = IoUringSocketChannel::class.java,
    )
}
