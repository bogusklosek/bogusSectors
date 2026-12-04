package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.EnvelopeCodec
import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.FrameDecoder
import dev.klosek.sectors.common.protocol.FrameVisitor
import dev.klosek.sectors.common.protocol.GoAwayReason
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import io.netty.bootstrap.ServerBootstrap
import io.netty.buffer.ByteBuf
import io.netty.channel.Channel
import io.netty.channel.ChannelFutureListener
import io.netty.channel.ChannelInitializer
import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.channel.nio.NioIoHandler
import io.netty.channel.socket.SocketChannel
import io.netty.channel.socket.nio.NioServerSocketChannel
import io.netty.handler.ssl.SslProvider
import kotlinx.serialization.protobuf.ProtoBuf
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal enum class RawMode { VERSION_MISMATCH, SILENT_AFTER_REGISTER }

// Test-only backend that answers REGISTER by hand, for behaviour PacketServer cannot produce.
internal class RawTestServer(certificates: TestCertificates, private val mode: RawMode) {
    val acceptedConnections = AtomicInteger(0)
    private val group = MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory())
    private val sslContext = certificates.server.serverContext(SslProvider.JDK)
    private val channel: Channel = ServerBootstrap()
        .group(group)
        .channel(NioServerSocketChannel::class.java)
        .childHandler(object : ChannelInitializer<SocketChannel>() {
            override fun initChannel(socket: SocketChannel) {
                acceptedConnections.incrementAndGet()
                socket.pipeline().addLast(
                    sslContext.newHandler(socket.alloc()),
                    FrameDecoder(maxFrameBytes = TEST_MAX_FRAME_BYTES, visitor = RawVisitor(socket)),
                )
            }
        })
        .bind(InetAddress.getLoopbackAddress(), 0)
        .sync()
        .channel()
    val port: Int = (channel.localAddress() as InetSocketAddress).port

    fun close() {
        channel.close().sync()
        group.shutdownGracefully(0, 1, TimeUnit.SECONDS).sync()
    }

    // The decoder owns the frame, so the visitor releases nothing.
    private inner class RawVisitor(private val socket: Channel) : FrameVisitor {
        override fun onRegister(version: Int, requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
            val out = socket.alloc().buffer()
            when (mode) {
                RawMode.VERSION_MISMATCH -> {
                    EnvelopeCodec.writeError(out = out, requestId = requestId, code = ErrorCode.VERSION_MISMATCH, message = "raw server refuses version ${version}")
                    socket.writeAndFlush(out).addListener(ChannelFutureListener.CLOSE)
                }
                RawMode.SILENT_AFTER_REGISTER -> {
                    val payload = ProtoBuf.encodeToByteArray(ProxyRegisterResponse.serializer(), ProxyRegisterResponse(accepted = true))
                    EnvelopeCodec.writeResponse(out = out, requestId = requestId, payload = payload)
                    socket.writeAndFlush(out)
                }
            }
        }

        override fun onRequest(requestId: Int, typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        }

        override fun onResponse(requestId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        }

        override fun onError(requestId: Int, code: ErrorCode, message: String) {
        }

        override fun onMessage(typeId: Int, frame: ByteBuf, payloadIndex: Int, payloadLength: Int) {
        }

        override fun onPing() {
        }

        override fun onPong() {
        }

        override fun onGoAway(reason: GoAwayReason) {
        }
    }
}
