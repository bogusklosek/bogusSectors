package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.ErrorCode
import dev.klosek.sectors.common.protocol.PROTOCOL_VERSION
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import io.netty.buffer.ByteBuf
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class RegistrationGateTest {
    private val pairs = mutableListOf<ConnectionPair>()

    @AfterTest
    fun releaseBuffers() {
        pairs.forEach { it.release() }
    }

    private fun pair(
        serverHandlers: PacketHandlers = acceptingHandlers(),
        serverSettings: ConnectionSettings = testSettings(side = ConnectionSide.SERVER),
        clientSettings: ConnectionSettings = testSettings(side = ConnectionSide.CLIENT),
    ): ConnectionPair = connectionPair(
        serverHandlers = serverHandlers,
        serverSettings = serverSettings,
        clientSettings = clientSettings,
    ).also { pairs += it }

    private fun ConnectionPair.register() {
        client.connection.register(ProxyRegisterRequest)
        settle()
    }

    @Test
    fun requestBeforeRegisterClosesTheServer() {
        val pair = pair()

        pair.client.connection.request(EchoRequest(text = "too early"))
        pair.settle()

        assertFalse(pair.server.channel.isActive)
        assertFalse(pair.server.connection.isOpen)
    }

    @Test
    fun messageBeforeRegisterClosesTheServer() {
        val pair = pair()

        pair.client.connection.send(Notice(text = "too early"))
        pair.settle()

        assertFalse(pair.server.channel.isActive)
    }

    @Test
    fun acceptedRegistrationAllowsLaterRequests() {
        val pair = pair()
        val accepted = pair.client.connection.register(ProxyRegisterRequest)
        pair.settle()
        assertTrue(accepted.value().accepted)

        val response = pair.client.connection.request(EchoRequest(text = "after"))
        pair.settle()

        assertEquals(expected = "after", actual = response.value().text)
        assertTrue(pair.server.channel.isActive)
    }

    @Test
    fun rejectedRegistrationDeliversTheAnswerThenClosesTheServer() {
        val pair = pair(serverHandlers = acceptingHandlers(accepted = false))

        val response = pair.client.connection.register(ProxyRegisterRequest)
        pair.settle()

        assertFalse(response.value().accepted)
        assertFalse(pair.server.channel.isActive)
    }

    @Test
    fun versionMismatchFailsTheClientWithVersionMismatchAndClosesTheServer() {
        val pair = pair()
        val response = pair.client.connection.register(ProxyRegisterRequest)
        pair.client.channel.runPendingTasks()
        val registerFrame = checkNotNull(pair.client.channel.readOutbound<ByteBuf>())
        // Length prefix (4 bytes) and kind (1 byte) come first; the protocol version is the u16 after them.
        registerFrame.setShort(5, PROTOCOL_VERSION + 1)
        pair.server.channel.writeInbound(registerFrame)
        pair.settle()

        val failure = assertIs<RemoteException>(failureOf(response))
        assertEquals(expected = ErrorCode.VERSION_MISMATCH, actual = failure.code)
        assertFalse(pair.server.channel.isActive)
    }

    @Test
    fun registeringAPacketThatIsNotARegistrationFailsWithUnknownTypeAndClosesTheServer() {
        val pair = pair()

        val response = pair.client.connection.register(EchoRequest(text = "not a registration"))
        pair.settle()

        assertEquals(expected = ErrorCode.UNKNOWN_TYPE, actual = assertIs<RemoteException>(failureOf(response)).code)
        assertFalse(pair.server.channel.isActive)
    }

    @Test
    fun registrationSentAsARequestFailsWithUnknownTypeAndDoesNotRunTheHandlerAgain() {
        val registrations = AtomicInteger()
        val handlers = PacketHandlers.Builder(testCatalog())
            .onRequest(ProxyRegisterRequest::class) { _, _ ->
                registrations.incrementAndGet()
                CompletableFuture.completedFuture(ProxyRegisterResponse(accepted = true))
            }
            .build()
        val pair = pair(serverHandlers = handlers)
        pair.register()

        val response = pair.client.connection.request(ProxyRegisterRequest)
        pair.settle()

        assertEquals(expected = ErrorCode.UNKNOWN_TYPE, actual = assertIs<RemoteException>(failureOf(response)).code)
        assertEquals(expected = 1, actual = registrations.get())
        assertTrue(pair.server.connection.isOpen)
    }

    @Test
    fun secondRegisterClosesTheServer() {
        val pair = pair()
        pair.register()

        pair.client.connection.register(ProxyRegisterRequest)
        pair.settle()

        assertFalse(pair.server.channel.isActive)
    }

    @Test
    fun noRegisterWithinTheRegistrationTimeoutClosesTheServer() {
        val pair = pair(serverSettings = testSettings(side = ConnectionSide.SERVER, registrationTimeout = 1.seconds))

        pair.server.channel.advanceTimeBy(900, TimeUnit.MILLISECONDS)
        pair.server.channel.runScheduledPendingTasks()
        assertTrue(pair.server.channel.isActive)

        pair.server.channel.advanceTimeBy(300, TimeUnit.MILLISECONDS)
        pair.server.channel.runScheduledPendingTasks()
        pair.server.channel.runPendingTasks()
        assertFalse(pair.server.channel.isActive)
    }

    @Test
    fun silentPeerIsClosedAfterTheReadIdleTimeout() {
        val pair = pair(serverSettings = testSettings(side = ConnectionSide.SERVER, readIdleTimeout = 1.seconds, registrationTimeout = 10.seconds))

        pair.server.channel.advanceTimeBy(900, TimeUnit.MILLISECONDS)
        pair.server.channel.runScheduledPendingTasks()
        assertTrue(pair.server.channel.isActive)

        pair.server.channel.advanceTimeBy(300, TimeUnit.MILLISECONDS)
        pair.server.channel.runScheduledPendingTasks()
        pair.server.channel.runPendingTasks()
        assertFalse(pair.server.channel.isActive)
    }

    @Test
    fun clientPingsKeepBothSidesOpenPastTheReadIdleTimeout() {
        val readIdle = 1.seconds
        val pair = pair(
            serverSettings = testSettings(side = ConnectionSide.SERVER, readIdleTimeout = readIdle),
            clientSettings = testSettings(side = ConnectionSide.CLIENT, readIdleTimeout = readIdle, pingInterval = 300.milliseconds),
        )
        pair.register()

        repeat(40) {
            pair.client.channel.advanceTimeBy(100, TimeUnit.MILLISECONDS)
            pair.server.channel.advanceTimeBy(100, TimeUnit.MILLISECONDS)
            pair.client.channel.runScheduledPendingTasks()
            pair.server.channel.runScheduledPendingTasks()
            pair.settle()
        }

        assertTrue(pair.client.connection.isOpen)
        assertTrue(pair.server.connection.isOpen)
    }
}
