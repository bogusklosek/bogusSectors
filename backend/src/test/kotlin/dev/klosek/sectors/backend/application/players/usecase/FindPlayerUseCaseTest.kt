package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeProxyRepository
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.sector.OnlinePlayer
import dev.klosek.sectors.common.sector.PlayerFindByIdRequest
import dev.klosek.sectors.common.sector.PlayerFindByNameRequest
import dev.klosek.sectors.common.sector.PlayerFindResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID

class FindPlayerUseCaseTest {
    private val proxies = FakeProxyRepository()
    private val findPlayer = FindPlayerUseCase(proxies)

    @Test
    fun `the proxy answers the lookup`() {
        val found = PlayerFindResponse(player = OnlinePlayer(uuid = UUID(0L, 1L), name = "Notch", sector = "world"))
        val asked = mutableListOf<Request<*>>()
        proxies.save(
            FakeGateway(serial = 1) { request ->
                asked += request
                found
            },
        )

        assertThat(findPlayer(PlayerFindByNameRequest(name = "Notch")).join()).isEqualTo(found)
        assertThat(asked).containsExactly(PlayerFindByNameRequest(name = "Notch"))
    }

    @Test
    fun `without a proxy the lookup fails`() {
        assertThatThrownBy { findPlayer(PlayerFindByIdRequest(uuid = UUID(0L, 1L))) }
            .isInstanceOf(IllegalStateException::class.java)
    }
}
