package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.backend.domain.repository.FakeGateway
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration

class RegisteredSectorTest {
    private val timeout = Duration.ofSeconds(5)
    private val spawn = sectorOf("spawn")
    private val stats = SectorStats(onlinePlayers = 3, mspt = 20.0)
    private val registered = RegisteredSector(descriptor = spawn, gateway = FakeGateway(serial = 1))

    @Test
    fun `heartbeat stores the stats and the time`() {
        val beat = registered.heartbeat(stats = stats, nowNanos = 42L)

        assertThat(beat.stats).isEqualTo(stats)
        assertThat(beat.lastHeartbeatNanos).isEqualTo(42L)
    }

    @Test
    fun `reserved slots last until the next heartbeat`() {
        val reserved = registered.heartbeat(stats = stats, nowNanos = 0L).reserveSlot().reserveSlot()

        assertThat(reserved.toActiveSector()?.reservedSlots).isEqualTo(2)
        assertThat(reserved.heartbeat(stats = stats, nowNanos = 1L).toActiveSector()?.reservedSlots).isZero()
    }

    @Test
    fun `a heartbeat exactly one timeout old is not stale, one nanosecond more is`() {
        val beat = registered.heartbeat(stats = stats, nowNanos = 0L)

        assertThat(beat.isStaleAt(nowNanos = timeout.toNanos(), timeout = timeout)).isFalse()
        assertThat(beat.isStaleAt(nowNanos = timeout.toNanos() + 1, timeout = timeout)).isTrue()
    }

    @Test
    fun `a sector without stats is never stale`() {
        assertThat(registered.isStaleAt(nowNanos = Long.MAX_VALUE, timeout = timeout)).isFalse()
    }

    @Test
    fun `deactivate makes the sector inactive`() {
        val beat = registered.heartbeat(stats = stats, nowNanos = 0L)

        assertThat(beat.toActiveSector()).isEqualTo(ActiveSector(descriptor = spawn, stats = stats))
        assertThat(beat.deactivate().toActiveSector()).isNull()
    }

    @Test
    fun `a blank sector id is rejected`() {
        assertThatThrownBy { SectorId("  ") }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
