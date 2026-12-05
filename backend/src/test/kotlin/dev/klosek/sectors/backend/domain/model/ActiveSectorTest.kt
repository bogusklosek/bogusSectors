package dev.klosek.sectors.backend.domain.model

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Test

class ActiveSectorTest {
    private val descriptor = sectorOf("spawn")

    @Test
    fun `a sector is full when its online players reach the maximum`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = descriptor.maxPlayers, mspt = 20.0))

        assertThat(sector.isFull).isTrue()
    }

    @Test
    fun `a sector below its maximum is not full`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = descriptor.maxPlayers - 1, mspt = 20.0))

        assertThat(sector.isFull).isFalse()
    }

    @Test
    fun `a sector over its maximum is full`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = descriptor.maxPlayers + 1, mspt = 20.0))

        assertThat(sector.isFull).isTrue()
    }

    @Test
    fun `reserved slots count toward fullness`() {
        val sector = ActiveSector(
            descriptor = descriptor,
            stats = SectorStats(onlinePlayers = descriptor.maxPlayers - 2, mspt = 20.0),
            reservedSlots = 2,
        )

        assertThat(sector.isFull).isTrue()
    }

    @Test
    fun `reserved slots count toward the player share of the load`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = 20, mspt = 10.0), reservedSlots = 5)

        assertThat(sector.load).isEqualTo(0.5)
    }

    @Test
    fun `load is the share of player slots when the tick budget has headroom`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = 25, mspt = 10.0))

        assertThat(sector.load).isEqualTo(0.5)
    }

    @Test
    fun `load is the share of the tick budget when it is the bottleneck`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = 5, mspt = 40.0))

        assertThat(sector.load).isCloseTo(0.8, within(1e-9))
    }
}
