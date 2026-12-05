package dev.klosek.sectors.paper.infra.paper.command

import net.kyori.adventure.text.Component
import org.bukkit.command.Command
import org.bukkit.command.CommandMap
import org.bukkit.command.CommandSender

/** Registers [PaperCommand]s straight in the server's [CommandMap], so they need no plugin.yml entry. */
class CommandRegistrar(
    private val commandMap: CommandMap,
    private val namespace: String,
    private val noPermissionMessage: Component,
) {

    fun register(command: PaperCommand): Unit {
        commandMap.register(namespace, CommandMapEntry(command = command, noPermissionMessage = noPermissionMessage))
    }
}

private class CommandMapEntry(
    private val command: PaperCommand,
    private val noPermissionMessage: Component,
) : Command(command.name, "", "/${command.name}", command.aliases) {

    init {
        permission = command.permission
    }

    override fun execute(sender: CommandSender, commandLabel: String, args: Array<out String>): Boolean {
        if (testPermissionSilent(sender)) command.execute(sender = sender, args = args.asList()) else sender.sendMessage(noPermissionMessage)
        return true
    }

    override fun tabComplete(sender: CommandSender, alias: String, args: Array<out String>): List<String> =
        if (testPermissionSilent(sender)) command.complete(sender = sender, args = args.asList()) else emptyList()
}
