package dev.klosek.sectors.backend.domain.model

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ActiveSectorTest {
    private val descriptor = sectorOf("spawn")

    @Test
    fun `a sector is full when its online players reach the maximum`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = descriptor.maxPlayers, tps = 20.0))

        assertThat(sector.isFull).isTrue()
    }

    @Test
    fun `a sector below its maximum is not full`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = descriptor.maxPlayers - 1, tps = 20.0))

        assertThat(sector.isFull).isFalse()
    }

    @Test
    fun `a sector over its maximum is full`() {
        val sector = ActiveSector(descriptor = descriptor, stats = SectorStats(onlinePlayers = descriptor.maxPlayers + 1, tps = 20.0))

        assertThat(sector.isFull).isTrue()
    }
}
