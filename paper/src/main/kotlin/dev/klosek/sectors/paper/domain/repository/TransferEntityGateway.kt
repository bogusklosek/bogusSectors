package dev.klosek.sectors.paper.domain.repository

import dev.klosek.sectors.common.transfer.TransferEntities
import java.util.UUID

interface TransferEntityGateway {

    /** Removes the vehicle the player rides alone and the animals they lead, and returns them serialized; nothing when offline. */
    fun detach(playerId: UUID): TransferEntities

    /** Spawns [entities] at the player, seats them in the vehicle and leashes the animals. Does nothing when they are offline. */
    fun attach(playerId: UUID, entities: TransferEntities): Unit
}
