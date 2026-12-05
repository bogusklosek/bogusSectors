package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.transfer.TransferRefusedReason
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class TransferringPlayersTest {
    private val playerId = UUID(0L, 1L)
    private var now = 0L
    private val players = TransferringPlayers(cooldown = 2.seconds, nanoTime = { now })

    @Test
    fun startedTransferLocksThePlayer() {
        assertNull(players.start(playerId))

        assertTrue(players.isTransferring(playerId))
        assertEquals(expected = TransferRefusedReason.ALREADY_TRANSFERRING, actual = players.start(playerId))
    }

    @Test
    fun releasedPlayerWaitsForTheCooldown() {
        players.start(playerId)
        players.release(playerId)

        assertFalse(players.isTransferring(playerId))
        now += 1.seconds.inWholeNanoseconds
        assertEquals(expected = TransferRefusedReason.TRANSFER_COOLDOWN, actual = players.start(playerId))
        now += 1.seconds.inWholeNanoseconds
        assertNull(players.start(playerId))
    }

    @Test
    fun forgetTellsWhetherThePlayerLeftMidTransferAndDropsTheCooldown() {
        players.start(playerId)
        assertTrue(players.forget(playerId))

        players.start(playerId)
        players.release(playerId)
        assertFalse(players.forget(playerId))
        assertNull(players.start(playerId))
    }

    @Test
    fun transferCooldownCountsDownAndExpires() {
        players.startTransferCooldown(playerId = playerId, duration = 15.seconds)

        now += 5.seconds.inWholeNanoseconds
        assertEquals(expected = 10.seconds, actual = players.transferCooldownLeft(playerId))
        now += 10.seconds.inWholeNanoseconds
        assertEquals(expected = Duration.ZERO, actual = players.transferCooldownLeft(playerId))
    }
}
