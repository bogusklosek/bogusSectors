package dev.klosek.sectors.paper.application.usecase

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.sector.playerStateOf
import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCancelledReason
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.transfer.TransferRefusedReason
import dev.klosek.sectors.common.transfer.TransferResult
import dev.klosek.sectors.common.types.BinaryData
import dev.klosek.sectors.paper.application.service.PlayerStateSaves
import dev.klosek.sectors.paper.application.service.TransferringPlayers
import dev.klosek.sectors.paper.domain.exception.PlayerStateCaptureCancelledException
import dev.klosek.sectors.paper.domain.exception.TransferNotSentException
import dev.klosek.sectors.paper.domain.repository.DepartureGateway
import dev.klosek.sectors.paper.domain.repository.PlayerStateGateway
import dev.klosek.sectors.paper.domain.repository.PlayerStateRepository
import dev.klosek.sectors.paper.domain.repository.TransferEntityGateway
import dev.klosek.sectors.paper.domain.repository.TransferGateway
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TransferPlayerUseCaseTest {
    private val playerId = UUID(0L, 1L)
    private val from = SectorLocation(x = 70.0, y = 64.0, z = 0.0, yaw = 0f, pitch = 0f)
    private val to = from.copy(x = 71.0)
    private val transferringPlayers = TransferringPlayers()
    private val transferEntities = FakeTransferEntities()
    private var saveAnswer: CompletableFuture<Boolean> = CompletableFuture.completedFuture(true)
    private val playerStateSaves = PlayerStateSaves(
        object : PlayerStateRepository {
            override fun save(state: PlayerState): CompletableFuture<Boolean> = saveAnswer
        },
    )

    @Test
    fun acceptedTransferSendsTheEntitiesAndKeepsThePlayerLocked() {
        val transfers = FakeTransfers(response = CompletableFuture.completedFuture(TransferResult.Accepted))

        val result = useCase(transfers = transfers)(playerId = playerId, from = from, to = to)

        assertEquals(expected = TransferResult.Accepted, actual = result.join())
        assertTrue(transferringPlayers.isTransferring(playerId))
        assertEquals(expected = transferEntities.detached, actual = transfers.sentEntities)
        assertEquals(expected = emptyList(), actual = transferEntities.attached)
    }

    @Test
    fun refusedTransferReleasesThePlayerAndPutsTheEntitiesBack() {
        val refused = TransferResult.Refused(TransferRefusedReason.FULL)

        val result = transferWith(CompletableFuture.completedFuture(refused))

        assertEquals(expected = refused, actual = result.join())
        assertFalse(transferringPlayers.isTransferring(playerId))
        assertEquals(expected = listOf(transferEntities.detached), actual = transferEntities.attached)
    }

    @Test
    fun unsentTransferReleasesThePlayerAndPutsTheEntitiesBack() {
        transferWith(CompletableFuture.failedFuture(TransferNotSentException(playerId = playerId, cause = RuntimeException("closed"))))

        assertFalse(transferringPlayers.isTransferring(playerId))
        assertEquals(expected = listOf(transferEntities.detached), actual = transferEntities.attached)
    }

    @Test
    fun transferWithAnUnknownOutcomeKeepsThePlayerLocked() {
        val pending = CompletableFuture<TransferResult>()
        transferWith(pending)

        pending.completeExceptionally(RuntimeException("request timed out"))

        assertTrue(transferringPlayers.isTransferring(playerId))
        assertEquals(expected = emptyList(), actual = transferEntities.attached)
    }

    @Test
    fun unreachableBackendReleasesThePlayerWithoutCapturingTheirState() {
        val playerStates = FakePlayerStates()
        val useCase = useCase(playerStates = playerStates, transfers = FakeTransfers(response = CompletableFuture(), isAvailable = false))

        val result = useCase(playerId = playerId, from = from, to = to)

        assertTrue(result.isCompletedExceptionally)
        assertFalse(transferringPlayers.isTransferring(playerId))
        assertEquals(expected = 0, actual = playerStates.captures)
        assertEquals(expected = 0, actual = transferEntities.detaches)
    }

    @Test
    fun lockedPlayerIsRefusedWithoutCapturingTheirState() {
        val playerStates = FakePlayerStates()
        val useCase = useCase(playerStates = playerStates)
        useCase(playerId = playerId, from = from, to = to)

        val second = useCase(playerId = playerId, from = from, to = to)

        assertEquals(expected = TransferResult.Refused(TransferRefusedReason.ALREADY_TRANSFERRING), actual = second.join())
        assertEquals(expected = 1, actual = playerStates.captures)
    }

    @Test
    fun pendingSaveRefusesTheTransferWithoutCapturingTheState() {
        saveAnswer = CompletableFuture()
        playerStateSaves.save(playerStateOf(uuid = playerId))
        val playerStates = FakePlayerStates()

        val result = useCase(playerStates = playerStates)(playerId = playerId, from = from, to = to)

        assertEquals(expected = TransferResult.Refused(TransferRefusedReason.ALREADY_TRANSFERRING), actual = result.join())
        assertEquals(expected = 0, actual = playerStates.captures)
        assertFalse(transferringPlayers.isTransferring(playerId))
    }

    @Test
    fun cancelledCaptureEndsAsCancelledAndReleasesThePlayer() {
        val useCase = useCase(playerStates = FakePlayerStates(captureFailure = PlayerStateCaptureCancelledException(playerId)))

        val result = useCase(playerId = playerId, from = from, to = to)

        assertEquals(expected = TransferResult.Cancelled(TransferCancelledReason.EVENT_CANCELLED), actual = result.join())
        assertFalse(transferringPlayers.isTransferring(playerId))
        assertEquals(expected = 0, actual = transferEntities.detaches)
    }

    @Test
    fun cancelledDepartureEndsAsCancelledWithoutCapturingTheState() {
        val playerStates = FakePlayerStates()
        val useCase = useCase(playerStates = playerStates, departures = FakeDepartures(allowed = false))

        val result = useCase(playerId = playerId, from = from, to = to)

        assertEquals(expected = TransferResult.Cancelled(TransferCancelledReason.EVENT_CANCELLED), actual = result.join())
        assertFalse(transferringPlayers.isTransferring(playerId))
        assertEquals(expected = 0, actual = playerStates.captures)
    }

    private fun transferWith(response: CompletableFuture<TransferResult>): CompletableFuture<TransferResult> =
        useCase(transfers = FakeTransfers(response = response))(playerId = playerId, from = from, to = to)

    private fun useCase(
        playerStates: PlayerStateGateway = FakePlayerStates(),
        transfers: TransferGateway = FakeTransfers(response = CompletableFuture()),
        departures: DepartureGateway = FakeDepartures(allowed = true),
    ): TransferPlayerUseCase =
        TransferPlayerUseCase(
            playerStates = playerStates,
            playerStateSaves = playerStateSaves,
            transfers = transfers,
            transferEntities = transferEntities,
            transferringPlayers = transferringPlayers,
            departures = departures,
            serverThread = Executor { it.run() },
        )

    private class FakePlayerStates(private val captureFailure: RuntimeException? = null) : PlayerStateGateway {
        var captures = 0

        override fun capture(playerId: UUID): PlayerState {
            captures++
            if (captureFailure != null) throw captureFailure
            return playerStateOf(uuid = playerId)
        }

        override fun apply(state: PlayerState): Unit = error("not used by transfers")
    }

    private class FakeTransfers(
        private val response: CompletableFuture<TransferResult>,
        override val isAvailable: Boolean = true,
    ) : TransferGateway {
        var sentEntities: TransferEntities? = null

        override fun transfer(
            state: PlayerState,
            from: SectorLocation,
            to: SectorLocation,
            cause: TransferCause,
            entities: TransferEntities,
            targetWorld: WorldType?,
            arrivalAction: ArrivalAction?,
        ): CompletableFuture<TransferResult> {
            sentEntities = entities
            return response
        }
    }

    private class FakeDepartures(private val allowed: Boolean) : DepartureGateway {
        override fun allowDeparture(playerId: UUID, cause: TransferCause): Boolean = allowed
    }

    private class FakeTransferEntities : TransferEntityGateway {
        val detached = TransferEntities(leashed = listOf(BinaryData(byteArrayOf(1))))
        val attached = mutableListOf<TransferEntities>()
        var detaches = 0

        override fun detach(playerId: UUID): TransferEntities {
            detaches++
            return detached
        }

        override fun attach(playerId: UUID, entities: TransferEntities): Unit {
            attached += entities
        }
    }
}
