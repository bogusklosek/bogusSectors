package dev.klosek.sectors.common.connection

import io.netty.bootstrap.Bootstrap
import io.netty.bootstrap.ServerBootstrap
import io.netty.channel.Channel
import io.netty.channel.ChannelInitializer
import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.channel.epoll.Epoll
import io.netty.handler.ssl.SslContext
import io.netty.handler.ssl.SslContextBuilder
import io.netty.handler.ssl.SslHandler
import io.netty.handler.ssl.SslProvider
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TIMEOUT_SECONDS = 10L

private class TlsConnection(
    val client: Channel,
    val clientSsl: SslHandler,
    val serverSsl: SslHandler,
)

class TlsTest {
    @Test
    fun mutualTlsHandshakeSucceedsOverNio(@TempDir directory: Path) {
        assertMutualTlsHandshakeSucceeds(TransportType.NIO, directory)
    }

    @Test
    fun mutualTlsHandshakeSucceedsOverEpoll(@TempDir directory: Path) {
        assumeTrue(Epoll.isAvailable())
        assertMutualTlsHandshakeSucceeds(TransportType.EPOLL, directory)
    }

    @Test
    fun clientCertificateFromAnotherAuthorityIsRejected(@TempDir directory: Path) {
        val trusted = TestCertificates.generate(directory.resolve("trusted"))
        val foreign = TestCertificates.generate(directory.resolve("foreign"))
        // The client trusts the server's CA, so only the server can reject it.
        val foreignClient = foreign.client.copy(trustedCertificates = trusted.client.trustedCertificates)
        withTlsConnection(
            transport = TransportType.NIO.resolve(),
            serverContext = trusted.server.serverContext(SslProvider.JDK),
            clientContext = foreignClient.clientContext(SslProvider.JDK),
            clientHost = "localhost",
        ) { connection -> assertServerRejectedClient(connection) }
    }

    @Test
    fun clientWithoutCertificateIsRejected(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val anonymousClient = SslContextBuilder
            .forClient()
            .trustManager(certificates.client.trustedCertificates.toFile())
            .build()
        withTlsConnection(
            transport = TransportType.NIO.resolve(),
            serverContext = certificates.server.serverContext(SslProvider.JDK),
            clientContext = anonymousClient,
            clientHost = "localhost",
        ) { connection -> assertServerRejectedClient(connection) }
    }

    @Test
    fun clientVerifyingAnotherHostNameIsRejected(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        withTlsConnection(
            transport = TransportType.NIO.resolve(),
            serverContext = certificates.server.serverContext(SslProvider.JDK),
            clientContext = certificates.client.clientContext(SslProvider.JDK),
            clientHost = "wrong.example",
        ) { connection ->
            val cause = checkNotNull(connection.clientSsl.handshakeFuture().cause()) { "client handshake succeeded" }
            assertContains(charSequence = cause.message.orEmpty(), other = "wrong.example")
        }
    }

    @Test
    fun openSslIsRejectedWithoutTcnative(@TempDir directory: Path) {
        val certificates = TestCertificates.generate(directory)
        val serverError = assertFailsWith<IllegalArgumentException> {
            certificates.server.serverContext(SslProvider.OPENSSL)
        }
        assertContains(charSequence = serverError.message.orEmpty(), other = "netty-tcnative")
        assertFailsWith<IllegalArgumentException> { certificates.client.clientContext(SslProvider.OPENSSL) }
    }

    private fun assertMutualTlsHandshakeSucceeds(transportType: TransportType, directory: Path) {
        val certificates = TestCertificates.generate(directory)
        withTlsConnection(
            transport = transportType.resolve(),
            serverContext = certificates.server.serverContext(SslProvider.JDK),
            clientContext = certificates.client.clientContext(SslProvider.JDK),
            clientHost = "localhost",
        ) { connection ->
            assertTrue(connection.clientSsl.handshakeFuture().isSuccess)
            assertTrue(connection.serverSsl.handshakeFuture().isSuccess)
            assertEquals(expected = "TLSv1.3", actual = connection.clientSsl.engine().session.protocol)
            assertEquals(expected = "TLSv1.3", actual = connection.serverSsl.engine().session.protocol)
            assertTrue(connection.serverSsl.engine().session.peerCertificates.isNotEmpty())
        }
    }

    // TLS 1.3: the client may finish before the server rejects it, so the server's result decides.
    private fun assertServerRejectedClient(connection: TlsConnection) {
        assertFalse(connection.serverSsl.handshakeFuture().isSuccess)
        assertTrue(connection.client.closeFuture().await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
    }

    private fun <T> withTlsConnection(
        transport: Transport,
        serverContext: SslContext,
        clientContext: SslContext,
        clientHost: String,
        check: (TlsConnection) -> T,
    ): T {
        val serverGroup = MultiThreadIoEventLoopGroup(1, transport.ioHandlerFactory)
        val clientGroup = MultiThreadIoEventLoopGroup(1, transport.ioHandlerFactory)
        try {
            val accepted = LinkedBlockingQueue<Channel>()
            val server = ServerBootstrap()
                .group(serverGroup)
                .channel(transport.serverChannelClass)
                .childHandler(object : ChannelInitializer<Channel>() {
                    override fun initChannel(channel: Channel) {
                        channel.pipeline().addLast(serverContext.newHandler(channel.alloc()))
                        accepted.add(channel)
                    }
                })
                .bind(InetAddress.getLoopbackAddress(), 0)
                .sync()
                .channel()
            val port = (server.localAddress() as InetSocketAddress).port
            val client = Bootstrap()
                .group(clientGroup)
                .channel(transport.socketChannelClass)
                .handler(object : ChannelInitializer<Channel>() {
                    override fun initChannel(channel: Channel) {
                        channel.pipeline().addLast(clientContext.newHandler(channel.alloc(), clientHost, port))
                    }
                })
                .connect(InetAddress.getLoopbackAddress(), port)
                .sync()
                .channel()
            val serverChild = accepted.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS) ?: error("no connection was accepted")
            try {
                val connection = TlsConnection(
                    client = client,
                    clientSsl = client.pipeline().get(SslHandler::class.java),
                    serverSsl = serverChild.pipeline().get(SslHandler::class.java),
                )
                awaitHandshake(connection.clientSsl)
                awaitHandshake(connection.serverSsl)
                return check(connection)
            } finally {
                serverChild.close().sync()
                client.close().sync()
                server.close().sync()
            }
        } finally {
            clientGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).awaitUninterruptibly()
            serverGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).awaitUninterruptibly()
        }
    }

    private fun awaitHandshake(handler: SslHandler) {
        assertTrue(handler.handshakeFuture().await(TIMEOUT_SECONDS, TimeUnit.SECONDS), "TLS handshake did not finish in time")
    }
}
