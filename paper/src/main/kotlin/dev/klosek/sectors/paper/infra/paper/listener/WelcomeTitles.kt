package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.common.transfer.TransferCause
import net.kyori.adventure.title.Title
import org.bukkit.entity.Player

/** What a player sees on arriving here: [join] when they connect to the server, [transfer] when another sector sent them. */
class WelcomeTitles(
    private val join: Title,
    private val transfer: Title,
) {
    fun show(player: Player, arrival: TransferCause?): Unit = player.showTitle(if (arrival == null) join else transfer)
}
