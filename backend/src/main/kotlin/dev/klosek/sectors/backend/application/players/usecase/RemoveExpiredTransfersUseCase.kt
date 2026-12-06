package dev.klosek.sectors.backend.application.players.usecase

import dev.klosek.sectors.backend.domain.repository.TransferRepository
import java.time.Duration

class RemoveExpiredTransfersUseCase(
    private val transfers: TransferRepository,
    private val transferTimeout: Duration,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    operator fun invoke(): Unit = transfers.removeExpired(nowNanos = nanoTime(), timeout = transferTimeout)
}
