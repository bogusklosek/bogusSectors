package dev.klosek.sectors.backend.application.sectors.usecase

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.ClientGateway
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.sector.ChannelMessageDelivery
import dev.klosek.sectors.common.sector.ChannelMessageSend
import dev.klosek.sectors.common.types.BinaryData
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RelayChannelMessageUseCaseTest {
    private val sectors = FakeSectorRepository()
    private val sender = FakeGateway(serial = 1)
    private val second = FakeGateway(serial = 2)
    private val third = FakeGateway(serial = 3)
    private val relay = RelayChannelMessageUseCase(sectors)
    private val payload = BinaryData(byteArrayOf(1, 2))
    private val delivery = ChannelMessageDelivery(channel = "shop:prices", payload = payload, source = "a")

    init {
        sectors.save(RegisteredSector(descriptor = sectorOf("a"), gateway = sender))
        sectors.save(RegisteredSector(descriptor = sectorOf("b"), gateway = second))
        sectors.save(RegisteredSector(descriptor = sectorOf("c"), gateway = third))
    }

    @Test
    fun `a broadcast reaches every sector but the sender`() {
        val queued = relay(gateway = sender, message = ChannelMessageSend(channel = "shop:prices", payload = payload))

        assertThat(queued).isEqualTo(2)
        assertThat(sender.sent).isEmpty()
        assertThat(second.sent).containsExactly(delivery)
        assertThat(third.sent).containsExactly(delivery)
    }

    @Test
    fun `a targeted message reaches only its sector`() {
        relay(gateway = sender, message = ChannelMessageSend(channel = "shop:prices", payload = payload, target = "c"))

        assertThat(second.sent).isEmpty()
        assertThat(third.sent).containsExactly(delivery)
    }

    @Test
    fun `an oversized message is dropped instead of thrown to the caller`() {
        sectors.save(RegisteredSector(descriptor = sectorOf("d"), gateway = OversizedGateway()))

        val queued = relay(gateway = sender, message = ChannelMessageSend(channel = "shop:prices", payload = payload, target = "d"))

        assertThat(queued).isZero()
    }

    @Test
    fun `a message from a connection that is not a sector is dropped`() {
        val queued = relay(gateway = FakeGateway(serial = 9), message = ChannelMessageSend(channel = "shop:prices", payload = payload))

        assertThat(queued).isZero()
        assertThat(second.sent).isEmpty()
    }
}

private class OversizedGateway : ClientGateway by FakeGateway(serial = 4) {
    override fun send(message: Message): Boolean = throw IllegalArgumentException("does not fit the frame limit")
}
