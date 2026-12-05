package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.Transfer
import dev.klosek.sectors.common.transfer.SectorLocation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val CONTENDERS = 16

class TransferRepositoryImplTest {
    private val repository = TransferRepositoryImpl()
    private val playerId = UUID(0L, 1L)
    private val source = SectorId("world-a")
    private val target = SectorId("world-b")
    private val location = SectorLocation(x = 10.5, y = 64.0, z = -3.5, yaw = 90.0f, pitch = 0.0f)

    @Test
    fun `a created transfer is found until it is removed`() {
        val transfer = Transfer(playerId = playerId, source = source, target = target, targetLocation = location, createdAtNanos = 1L)

        assertThat(repository.create(transfer)).isTrue()
        assertThat(repository.findByPlayer(playerId)).isEqualTo(transfer)

        assertThat(repository.remove(transfer)).isTrue()
        assertThat(repository.findByPlayer(playerId)).isNull()
    }

    @Test
    fun `a second transfer for the same player is refused while the first is stored`() {
        val first = Transfer(playerId = playerId, source = source, target = target, targetLocation = location, createdAtNanos = 1L)
        repository.create(first)

        assertThat(repository.create(Transfer(playerId = playerId, source = source, target = target, targetLocation = location, createdAtNanos = 2L))).isFalse()
        assertThat(repository.findByPlayer(playerId)).isEqualTo(first)
    }

    @Test
    fun `remove ignores a different transfer of the same player`() {
        val stored = Transfer(playerId = playerId, source = source, target = target, targetLocation = location, createdAtNanos = 1L)
        repository.create(stored)

        assertThat(repository.remove(Transfer(playerId = playerId, source = source, target = target, targetLocation = location, createdAtNanos = 2L))).isFalse()
        assertThat(repository.findByPlayer(playerId)).isEqualTo(stored)
    }

    @Test
    @Timeout(value = 15, unit = TimeUnit.SECONDS)
    fun `concurrent creates for one player store exactly one transfer`() {
        val startGate = CountDownLatch(1)
        val results = ConcurrentLinkedQueue<Boolean>()
        val contenders = List(CONTENDERS) { index ->
            thread(start = false) {
                startGate.await()
                results += repository.create(Transfer(playerId = playerId, source = source, target = target, targetLocation = location, createdAtNanos = index.toLong()))
            }
        }
        contenders.forEach { contender -> contender.start() }
        startGate.countDown()
        contenders.forEach { contender -> contender.join() }

        assertThat(results).hasSize(CONTENDERS)
        assertThat(results.count { created -> created }).isEqualTo(1)
    }
}
