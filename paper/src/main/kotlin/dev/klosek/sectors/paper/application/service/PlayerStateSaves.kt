package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.paper.domain.exception.PlayerStateTooLargeException
import dev.klosek.sectors.paper.domain.repository.PlayerStateRepository
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ConcurrentHashMap

/**
 * Sends the states captured on this sector to the backend and keeps each one until the backend answers it. Thread-safe.
 *
 * A player with an unanswered state may not log in here (see [deliverUnanswered]), so no newer state of theirs can exist on
 * this sector while an older one is still being resent.
 */
class PlayerStateSaves(
    private val repository: PlayerStateRepository,
) {
    private val unanswered = ConcurrentHashMap<UUID, PlayerState>()
    private val lastSends = ConcurrentHashMap<UUID, CompletableFuture<Boolean>>()

    /**
     * Completes with true when the backend saved [state] and false when it refused it because another sector owns the player.
     * A failed save is kept for [retryUnanswered], unless it is a [PlayerStateTooLargeException]: resending cannot help that one.
     */
    fun save(state: PlayerState): CompletableFuture<Boolean> {
        unanswered[state.uuid] = state
        return send(state)
    }

    /** Resends every unanswered state. The returned future never fails; it completes once every resend is answered or failed. */
    fun retryUnanswered(): CompletableFuture<Void> =
        CompletableFuture.allOf(*unanswered.values.map { send(it).exceptionally { false } }.toTypedArray())

    /** Resends the player's unanswered state, if any, and completes with true once none is left, so they may log in. Never fails. */
    fun deliverUnanswered(playerId: UUID): CompletableFuture<Boolean> {
        val state = unanswered[playerId] ?: return CompletableFuture.completedFuture(true)
        return send(state).handle { _, _ -> !unanswered.containsKey(playerId) }
    }

    /** True while a state of the player waits for the backend's answer. */
    fun isPending(playerId: UUID): Boolean = unanswered.containsKey(playerId)

    fun unansweredCount(): Int = unanswered.size

    // The backend could store two states sent at once in either order, so a player's send waits for the answer to their last one.
    private fun send(state: PlayerState): CompletableFuture<Boolean> {
        val sent = CompletableFuture<Boolean>()
        val previous = lastSends.put(state.uuid, sent) ?: CompletableFuture.completedFuture(true)
        previous.handle { _, _ -> }
            .thenCompose { repository.save(state) }
            .whenComplete { saved, failure ->
                val cause = failure?.let { (it as? CompletionException)?.cause ?: it }
                if (cause == null || cause is PlayerStateTooLargeException) unanswered.remove(state.uuid, state)
                lastSends.remove(state.uuid, sent)
                if (cause == null) sent.complete(saved) else sent.completeExceptionally(cause)
            }
        return sent
    }
}
