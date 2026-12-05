package dev.klosek.sectors.paper.infra.paper.command

import dev.klosek.sectors.paper.domain.repository.SectorDirectoryGateway
import dev.klosek.sectors.paper.infra.config.MessageSettings
import dev.klosek.sectors.paper.infra.config.toComponent
import dev.klosek.sectors.paper.infra.paper.gui.SectorStatsGui
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.concurrent.Executor

/** `/sectors` opens the stats of every active sector. */
class SectorStatsCommand(
    private val directory: SectorDirectoryGateway,
    private val statsGui: SectorStatsGui,
    messages: MessageSettings,
    private val serverThread: Executor,
) : PaperCommand {
    override val name: String = "sectors"
    override val permission: String = "sectors.stats"

    private val playersOnly = messages.playersOnly.toComponent()
    private val sectorsUnavailable = messages.sectorsUnavailable.toComponent()

    override fun execute(sender: CommandSender, args: List<String>): Unit {
        if (sender !is Player) return sender.sendMessage(playersOnly)
        directory.activeSectors().whenCompleteAsync(
            { sectors, failure ->
                when {
                    !sender.isOnline -> Unit
                    failure != null -> sender.sendMessage(sectorsUnavailable)
                    else -> statsGui.open(player = sender, sectors = sectors)
                }
            },
            serverThread,
        )
    }
}
