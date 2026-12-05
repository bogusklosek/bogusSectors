package dev.klosek.sectors.paper.infra.paper.adapter

import dev.klosek.sectors.common.sector.SectorRespawnPoint
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin

/** The respawn point of a player whose bed is on another sector, kept on the player because this world cannot hold it. */
class RemoteRespawnPoints(plugin: Plugin) {
    private val key = NamespacedKey(plugin, "remote_respawn_point")

    fun get(player: Player): SectorRespawnPoint? {
        val values = player.persistentDataContainer.get(key, PersistentDataType.LIST.doubles())?.takeIf { it.size == 4 } ?: return null
        return SectorRespawnPoint(x = values[0], y = values[1], z = values[2], yaw = values[3].toFloat())
    }

    fun set(player: Player, point: SectorRespawnPoint?): Unit {
        if (point == null) {
            player.persistentDataContainer.remove(key)
            return
        }
        player.persistentDataContainer.set(key, PersistentDataType.LIST.doubles(), listOf(point.x, point.y, point.z, point.yaw.toDouble()))
    }
}
