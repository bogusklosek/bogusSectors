package dev.klosek.sectors.paper.infra.integration

import me.clip.placeholderapi.expansion.PlaceholderExpansion
import org.bukkit.OfflinePlayer

/** PlaceholderAPI's `%sectors_sector%`: the name of the sector the player is on. */
class SectorPlaceholderExpansion(
    private val sectorName: String,
    private val pluginVersion: String,
) : PlaceholderExpansion() {

    override fun getIdentifier(): String = "sectors"

    override fun getAuthor(): String = "bogusklosek"

    override fun getVersion(): String = pluginVersion

    // Registered by this plugin rather than downloaded, so /papi reload must keep it.
    override fun persist(): Boolean = true

    override fun onRequest(player: OfflinePlayer?, params: String): String? {
        if (params != "sector") return null
        // A player not online here is offline or on another sector, and this server cannot tell which.
        return if (player?.isOnline == true) sectorName else ""
    }
}
