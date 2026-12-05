package dev.klosek.sectors.backend.infra.persistence.adapter

import dev.klosek.sectors.backend.application.sectors.usecase.EvictInactiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.ListActiveSectorsUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RecordSectorHeartbeatUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.RegisterSectorUseCase
import dev.klosek.sectors.backend.application.sectors.usecase.UnregisterClientUseCase
import dev.klosek.sectors.backend.domain.model.SectorId
import dev.klosek.sectors.backend.domain.model.SectorStats
import dev.klosek.sectors.backend.domain.model.sectorOf
import dev.klosek.sectors.backend.domain.repository.FakeGateway
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.random.Random

private const val THREAD_COUNT = 8
private const val OPERATIONS_PER_THREAD = 12_500
private const val SECTOR_COUNT = 16
private const val EVICTION_CLOCK_JUMP_ODDS = 10

private class Registration(val sectorId: SectorId, val gateway: FakeGateway)

class SectorRegistrationConcurrencyTest {
    private val inactiveTimeout = Duration.ofSeconds(5)
    private val clock = AtomicLong(0L)
    private val sectors = SectorRepositoryImpl()
    private val proxies = ProxyRepositoryImpl()
    private val registerSector = RegisterSectorUseCase(sectors = sectors)
    private val recordHeartbeat = RecordSectorHeartbeatUseCase(sectors = sectors, nanoTime = clock::get)
    private val unregisterClient = UnregisterClientUseCase(sectors = sectors, proxies = proxies)
    private val evictInactive = EvictInactiveSectorsUseCase(
        sectors = sectors,
        inactiveTimeout = inactiveTimeout,
        nanoTime = clock::get,
    )
    private val listActive = ListActiveSectorsUseCase(sectors = sectors)
    private val descriptors = List(SECTOR_COUNT) { index -> sectorOf("sector-$index") }
    private val serials = AtomicInteger(0)
    private val registrations = ConcurrentLinkedQueue<Registration>()

    @Test
    @Timeout(value = 15, unit = TimeUnit.SECONDS)
    fun `concurrent use cases keep the repository consistent`() {
        val failures = ConcurrentLinkedQueue<Throwable>()
        val startGate = CountDownLatch(1)
        val workers = List(THREAD_COUNT) { seed ->
            thread(start = false) {
                startGate.await()
                try {
                    runOperations(seed)
                } catch (failure: Throwable) {
                    failures += failure
                }
            }
        }
        workers.forEach { worker -> worker.start() }
        startGate.countDown()
        workers.forEach { worker -> worker.join() }
        assertThat(failures).isEmpty()

        val openRegistrations = registrations.filter { registration -> registration.gateway.isOpen }
        openRegistrations.forEach { registration -> heartbeatFrom(registration.gateway) }
        assertOutcome(openRegistrations)
    }

    private fun runOperations(seed: Int) {
        val random = Random(seed)
        val current = arrayOfNulls<FakeGateway>(SECTOR_COUNT)
        repeat(OPERATIONS_PER_THREAD) {
            val index = random.nextInt(SECTOR_COUNT)
            when (random.nextInt(100)) {
                in 0 until 35 -> {
                    val gateway = FakeGateway(serial = serials.incrementAndGet())
                    registrations += Registration(sectorId = descriptors[index].id, gateway = gateway)
                    current[index] = gateway
                    registerSector(descriptor = descriptors[index], gateway = gateway)
                }
                in 35 until 70 -> current[index]?.let { gateway -> heartbeatFrom(gateway) }
                in 70 until 80 -> current[index]?.let { gateway ->
                    gateway.close()
                    unregisterClient(gateway = gateway)
                    current[index] = null
                }
                in 80 until 90 -> {
                    if (random.nextInt(EVICTION_CLOCK_JUMP_ODDS) == 0) clock.addAndGet(inactiveTimeout.toNanos() + 1)
                    evictInactive()
                }
                else -> {
                    val ids = listActive().map { sector -> sector.descriptor.id }
                    assertThat(ids).doesNotHaveDuplicates()
                }
            }
        }
    }

    private fun heartbeatFrom(gateway: FakeGateway): Boolean =
        recordHeartbeat(gateway = gateway, stats = SectorStats(onlinePlayers = gateway.serial, mspt = 20.0))

    private fun assertOutcome(openRegistrations: List<Registration>) {
        val snapshot = listActive()
        assertThat(snapshot).isNotEmpty()
        assertThat(snapshot.map { sector -> sector.descriptor.id }).doesNotHaveDuplicates()

        val gatewaysBySerial = registrations.associateBy { registration -> registration.gateway.serial }
        snapshot.forEach { sector ->
            val gateway = gatewaysBySerial[sector.stats.onlinePlayers]?.gateway
            assertThat(gateway?.isOpen).isTrue()
        }

        // Replaced sessions are closed, so every open registration is the current owner of its id.
        assertThat(openRegistrations.map { registration -> registration.sectorId }).doesNotHaveDuplicates()
        val snapshotById = snapshot.associateBy { sector -> sector.descriptor.id }
        openRegistrations.forEach { registration ->
            assertThat(snapshotById[registration.sectorId]?.stats?.onlinePlayers)
                .isEqualTo(registration.gateway.serial)
        }
    }
}
