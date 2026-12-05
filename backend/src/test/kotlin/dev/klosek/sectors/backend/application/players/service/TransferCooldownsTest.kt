package dev.klosek.sectors.backend.application.players.service

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class TransferCooldownsTest {
    private val clock = AtomicLong(0L)
    private val cooldowns = TransferCooldowns(cooldown = Duration.ofSeconds(15), nanoTime = clock::get)

    @Test
    fun expiredCooldownsOfPlayersWhoNeverReturnAreSweptByALaterTransfer() {
        cooldowns.start(UUID(0L, 1L))
        cooldowns.start(UUID(0L, 2L))
        clock.addAndGet(Duration.ofSeconds(15).toNanos())

        cooldowns.start(UUID(0L, 3L))

        assertThat(cooldowns.trackedPlayers()).isEqualTo(1)
        assertThat(cooldowns.remaining(UUID(0L, 3L))).isEqualTo(Duration.ofSeconds(15))
    }

    @Test
    fun runningCooldownsSurviveTheSweep() {
        cooldowns.start(UUID(0L, 1L))
        clock.addAndGet(Duration.ofSeconds(10).toNanos())
        cooldowns.start(UUID(0L, 2L))
        clock.addAndGet(Duration.ofSeconds(5).toNanos())

        cooldowns.start(UUID(0L, 3L))

        assertThat(cooldowns.trackedPlayers()).isEqualTo(2)
        assertThat(cooldowns.remaining(UUID(0L, 2L))).isEqualTo(Duration.ofSeconds(10))
    }
}
