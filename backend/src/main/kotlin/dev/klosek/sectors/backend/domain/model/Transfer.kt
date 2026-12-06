package dev.klosek.sectors.backend.domain.model

import dev.klosek.sectors.common.transfer.ArrivalAction
import dev.klosek.sectors.common.transfer.SectorLocation
import dev.klosek.sectors.common.transfer.TransferCause
import dev.klosek.sectors.common.transfer.TransferEntities
import java.time.Duration
import java.util.UUID

data class Transfer(
    val playerId: UUID,
    val source: SectorId,
    val target: SectorId,
    val targetLocation: SectorLocation,
    val createdAtNanos: Long,
    val cause: TransferCause = TransferCause.MOVE,
    val entities: TransferEntities = TransferEntities(),
    val arrivalAction: ArrivalAction? = null,
) {
    fun isExpiredAt(nowNanos: Long, timeout: Duration): Boolean = nowNanos - createdAtNanos >= timeout.toNanos()
}
