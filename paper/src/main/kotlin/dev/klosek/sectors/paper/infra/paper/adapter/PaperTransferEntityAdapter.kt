package dev.klosek.sectors.paper.infra.paper.adapter

import dev.klosek.sectors.common.transfer.TransferEntities
import dev.klosek.sectors.common.types.BinaryData
import dev.klosek.sectors.paper.domain.repository.TransferEntityGateway
import io.papermc.paper.entity.Leashable
import org.bukkit.Server
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import java.util.UUID

// Vanilla breaks a lead stretched past 10 blocks, so nothing further away can still be leashed to the player.
private const val LEASH_SEARCH_RADIUS = 12.0

// Server.unsafe is the only Paper API with a binary entity format that records the data version, so a sector on a newer
// server upgrades what an older one sent.
@Suppress("DEPRECATION")
class PaperTransferEntityAdapter(
    private val server: Server,
) : TransferEntityGateway {

    override fun detach(playerId: UUID): TransferEntities {
        val player = server.getPlayer(playerId) ?: return TransferEntities()
        val vehicle = player.vehicle?.takeIf { it !is Player && it.vehicle == null && it.passengers == listOf(player) }
        val leashed = player.getNearbyEntities(LEASH_SEARCH_RADIUS, LEASH_SEARCH_RADIUS, LEASH_SEARCH_RADIUS)
            .filterIsInstance<Leashable>()
            .filter { it !== vehicle && it.passengers.isEmpty() && it.isLeashed && it.leashHolder == player }
        // Everything is serialized before anything is removed, so a failure leaves the world as it was.
        val entities = TransferEntities(
            vehicle = vehicle?.let { serialize(it) },
            leashed = leashed.map { serialize(it) },
        )
        leashed.forEach { entity ->
            entity.setLeashHolder(null)
            entity.remove()
        }
        vehicle?.remove()
        return entities
    }

    override fun attach(playerId: UUID, entities: TransferEntities): Unit {
        val player = server.getPlayer(playerId) ?: return
        entities.vehicle?.let { spawn(data = it, player = player) }?.addPassenger(player)
        entities.leashed.forEach { data -> (spawn(data = data, player = player) as? Leashable)?.setLeashHolder(player) }
    }

    private fun serialize(entity: Entity): BinaryData = BinaryData(server.unsafe.serializeEntity(entity))

    private fun spawn(data: BinaryData, player: Player): Entity? {
        val entity = server.unsafe.deserializeEntity(data.value, player.world)
        return entity.takeIf { it.spawnAt(player.location) }
    }
}
