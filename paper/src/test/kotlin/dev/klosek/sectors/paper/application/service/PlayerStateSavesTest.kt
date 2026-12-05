package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.playerStateOf
import dev.klosek.sectors.paper.domain.exception.PlayerStateTooLargeException
import dev.klosek.sectors.paper.domain.repository.PlayerStateRepository
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerStateSavesTest {
    private val playerId = UUID(0L, 1L)
    private val state = playerStateOf(uuid = playerId)
    private val repository = FakeRepository()
    private val saves = PlayerStateSaves(repository)

    @Test
    fun failedSaveBlocksTheLoginUntilARetryIsAnswered() {
        repository.next = CompletableFuture.failedFuture(RuntimeException("request timed out"))
        saves.save(state)
        assertFalse(saves.deliverUnanswered(playerId).join())

        repository.next = CompletableFuture.completedFuture(true)
        saves.retryUnanswered().join()

        assertTrue(saves.deliverUnanswered(playerId).join())
        assertEquals(expected = 3, actual = repository.sent)
    }

    @Test
    fun refusedSaveIsNotResent() {
        repository.next = CompletableFuture.completedFuture(false)

        assertFalse(saves.save(state).join())
        saves.retryUnanswered().join()

        assertEquals(expected = 1, actual = repository.sent)
    }

    @Test
    fun stateTooLargeToSendIsDroppedSoThePlayerCanLogIn() {
        repository.next = CompletableFuture.failedFuture(PlayerStateTooLargeException(playerId = playerId, cause = IllegalArgumentException()))
        saves.save(state)

        assertTrue(saves.deliverUnanswered(playerId).join())
        assertEquals(expected = 0, actual = saves.unansweredCount())
    }

    @Test
    fun nextSaveWaitsForTheAnswerToThePreviousOne() {
        val firstAnswer = CompletableFuture<Boolean>()
        repository.next = firstAnswer
        saves.save(state)
        repository.next = CompletableFuture.completedFuture(true)

        val second = saves.save(state.copy(name = "Alex"))

        assertEquals(expected = 1, actual = repository.sent)
        assertTrue(saves.isPending(playerId))
        firstAnswer.complete(true)
        assertTrue(second.join())
        assertEquals(expected = 2, actual = repository.sent)
        assertFalse(saves.isPending(playerId))
    }

    private class FakeRepository : PlayerStateRepository {
        var next: CompletableFuture<Boolean> = CompletableFuture.completedFuture(true)
        var sent = 0

        override fun save(state: PlayerState): CompletableFuture<Boolean> {
            sent++
            return next
        }
    }
}
