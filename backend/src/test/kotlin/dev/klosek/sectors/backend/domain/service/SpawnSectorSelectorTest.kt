package dev.klosek.sectors.backend.domain.service

import dev.klosek.sectors.backend.domain.model.RegisteredSector
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import dev.klosek.sectors.backend.domain.repository.FakeSectorRepository
import dev.klosek.sectors.common.sector.SectorType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SpawnSectorSelectorTest {
    private val sectors = FakeSectorRepository()
    private val selector = SpawnSectorSelector(sectors = sectors)

    @Test
    fun `picks the spawn sector with the lowest load`() {
        register("spawn-busy", SectorType.SPAWN, stats(online = 20))
        register("spawn-idle", SectorType.SPAWN, stats(online = 5))

        assertThat(selector.reserveSlot()?.descriptor?.id?.value).isEqualTo("spawn-idle")
    }

    @Test
    fun `skips world sectors even when they are emptier`() {
        register("world", SectorType.WORLD, stats(online = 0))
        register("spawn", SectorType.SPAWN, stats(online = 10))

        assertThat(selector.reserveSlot()?.descriptor?.id?.value).isEqualTo("spawn")
    }

    @Test
    fun `skips full spawn sectors even when their tick load is lower`() {
        register("spawn-full", SectorType.SPAWN, stats(online = 50, mspt = 5.0))
        register("spawn-laggy", SectorType.SPAWN, stats(online = 1, mspt = 60.0))

        assertThat(selector.reserveSlot()?.descriptor?.id?.value).isEqualTo("spawn-laggy")
    }

    @Test
    fun `skips spawn sectors without stats`() {
        register("spawn-inactive", SectorType.SPAWN, stats = null)
        register("spawn-active", SectorType.SPAWN, stats(online = 10))

        assertThat(selector.reserveSlot()?.descriptor?.id?.value).isEqualTo("spawn-active")
    }

    @Test
    fun `returns null when no spawn sector can take a player`() {
        register("world", SectorType.WORLD, stats(online = 0))

        assertThat(selector.reserveSlot()).isNull()
    }

    @Test
    fun `spreads joins that arrive before the next heartbeat`() {
        register("spawn-a", SectorType.SPAWN, stats(online = 0))
        register("spawn-b", SectorType.SPAWN, stats(online = 0))

        val picks = List(10) { selector.reserveSlot()?.descriptor?.id?.value }

        assertThat(picks.groupingBy { it }.eachCount()).isEqualTo(mapOf("spawn-a" to 5, "spawn-b" to 5))
    }

    @Test
    fun `stops routing to a spawn once reserved slots fill it`() {
        register("spawn", SectorType.SPAWN, stats(online = 49))

        assertThat(selector.reserveSlot()?.descriptor?.id?.value).isEqualTo("spawn")
        assertThat(selector.reserveSlot()).isNull()
    }

    @Test
    fun `breaks a load tie with the lower mspt`() {
        register("spawn-busy-ticks", SectorType.SPAWN, stats(online = 10, mspt = 8.0))
        register("spawn-calm-ticks", SectorType.SPAWN, stats(online = 10, mspt = 5.0))

        assertThat(selector.reserveSlot()?.descriptor?.id?.value).isEqualTo("spawn-calm-ticks")
    }

    @Test
    fun `leastLoaded picks the least loaded open spawn without reserving a slot`() {
        register("spawn-busy", SectorType.SPAWN, stats(online = 20))
        register("spawn-idle", SectorType.SPAWN, stats(online = 5))

        assertThat(selector.leastLoaded()?.descriptor?.id?.value).isEqualTo("spawn-idle")
        assertThat(sectors.findById(SectorId("spawn-idle"))?.reservedSlots).isEqualTo(0)
    }

    private fun stats(online: Int, mspt: Double = 5.0): SectorStats = SectorStats(onlinePlayers = online, mspt = mspt)

    private fun register(id: String, type: SectorType, stats: SectorStats?) {
        sectors.save(RegisteredSector(descriptor = sectorOf(id).copy(type = type), gateway = FakeGateway(serial = 1), stats = stats))
    }
}
