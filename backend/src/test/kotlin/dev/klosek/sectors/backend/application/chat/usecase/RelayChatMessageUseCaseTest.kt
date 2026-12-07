package dev.klosek.sectors.backend.application.chat.usecase

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.common.sector.ChatMessage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RelayChatMessageUseCaseTest {
    private val sectors = FakeSectorRepository()
    private val sender = FakeGateway(serial = 1)
    private val second = FakeGateway(serial = 2)
    private val third = FakeGateway(serial = 3)
    private val relay = RelayChatMessageUseCase(sectors)
    private val message = ChatMessage(component = """{"text":"hi"}""")

    init {
        sectors.save(RegisteredSector(descriptor = sectorOf("a"), gateway = sender))
        sectors.save(RegisteredSector(descriptor = sectorOf("b"), gateway = second))
        sectors.save(RegisteredSector(descriptor = sectorOf("c"), gateway = third))
    }

    @Test
    fun `a chat message reaches every sector but the sender`() {
        relay(gateway = sender, message = message)

        assertThat(sender.sent).isEmpty()
        assertThat(second.sent).containsExactly(message)
        assertThat(third.sent).containsExactly(message)
    }

    @Test
    fun `a chat message from a connection that is not a sector is dropped`() {
        relay(gateway = FakeGateway(serial = 9), message = message)

        assertThat(second.sent).isEmpty()
        assertThat(third.sent).isEmpty()
    }
}
