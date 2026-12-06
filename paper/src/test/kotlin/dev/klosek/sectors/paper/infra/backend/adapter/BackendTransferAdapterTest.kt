package dev.klosek.sectors.paper.infra.backend.adapter

import dev.klosek.sectors.common.connection.BackendClient
import dev.klosek.sectors.common.connection.BackendClientSettings
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.connection.RequestNotSentException
import dev.klosek.sectors.common.connection.TestCertificates
import dev.klosek.sectors.common.connection.TransportType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.sector.playerStateOf
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import io.netty.handler.ssl.SslProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CompletionException
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class BackendTransferAdapterTest {
    @Test
    fun transferOnAClientThatIsNotRegisteredIsReportedAsNotSent(@TempDir directory: Path) {
        val packets = PacketTypes(emptyList())
        val client = BackendClient(
            settings = BackendClientSettings(
                host = "127.0.0.1",
                port = 1,
                tls = TestCertificates.generate(directory).client,
                sslProvider = SslProvider.JDK,
                transport = TransportType.NIO,
                maxFrameBytes = 64 * 1024,
                connectTimeout = 1.seconds,
                handshakeTimeout = 1.seconds,
                requestTimeout = 1.seconds,
                pingInterval = 500.milliseconds,
                readIdleTimeout = 1.seconds,
                reconnectMinDelay = 50.milliseconds,
                reconnectMaxDelay = 500.milliseconds,
                handlerThreads = 1,
            ),
            packets = packets,
            handlers = PacketHandlers.Builder(packets).build(),
            registration = ProxyRegisterRequest,
        )
        val location = SectorLocation(x = 0.0, y = 64.0, z = 0.0, yaw = 0f, pitch = 0f)

        try {
            val result = BackendTransferAdapter(client).transfer(
                state = playerStateOf(),
                from = location,
                to = location,
                cause = TransferCause.MOVE,
                entities = TransferEntities(),
                targetWorld = null,
                arrivalAction = null,
            )

            val failure = assertIs<TransferNotSentException>(assertFailsWith<CompletionException> { result.join() }.cause)
            assertIs<RequestNotSentException>(failure.cause)
        } finally {
            client.close().get(5, TimeUnit.SECONDS)
        }
    }
}
