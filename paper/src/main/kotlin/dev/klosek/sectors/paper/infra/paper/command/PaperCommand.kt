package dev.klosek.sectors.paper.infra.paper.command

import org.bukkit.command.CommandSender

/** A command that [CommandRegistrar] puts in the server's command map. */
interface PaperCommand {
    val name: String
    val aliases: List<String> get() = emptyList()

    /** Checked before [execute] and [complete]; null lets everyone use the command. */
    val permission: String? get() = null

    fun execute(sender: CommandSender, args: List<String>): Unit

    fun complete(sender: CommandSender, args: List<String>): List<String> = emptyList()
}
