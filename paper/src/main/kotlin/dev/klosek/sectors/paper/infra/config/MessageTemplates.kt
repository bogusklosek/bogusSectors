package dev.klosek.sectors.paper.infra.config

import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.paper.infra.paper.listener.WelcomeTitles
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.kyori.adventure.title.Title
import java.util.Locale
import kotlin.math.roundToInt

private val PLACEHOLDER = Regex("""\{([a-z_]+)}""")

/** Parses this MiniMessage template; each `{key}` is filled by the [placeholders] tag named `key`. */
fun String.toComponent(vararg placeholders: TagResolver): Component =
    MiniMessage.miniMessage().deserialize(replace(PLACEHOLDER, "<$1>"), *placeholders)

/** The `{key}` values of [sector]; the status, type and world labels come from this config and may hold MiniMessage tags. */
fun MessageSettings.sectorPlaceholders(sector: SectorInfo): TagResolver =
    TagResolver.resolver(
        Placeholder.unparsed("name", sector.name),
        Placeholder.unparsed("id", sector.id),
        Placeholder.component("type", (sectorTypes[sector.type] ?: sector.type.name).toComponent()),
        Placeholder.component("world", (worlds[sector.world] ?: sector.world.name).toComponent()),
        Placeholder.component("status", (statuses[sector.status] ?: sector.status.name).toComponent()),
        Placeholder.unparsed("players", sector.onlinePlayers.toString()),
        Placeholder.unparsed("max_players", sector.maxPlayers.toString()),
        Placeholder.unparsed("mspt", formatMspt(sector.mspt)),
        Placeholder.unparsed("load", (sector.mspt * 100 / MILLISECONDS_PER_TICK).roundToInt().toString()),
    )

/** Rendered once: this sector's name and type do not change while the server runs. */
fun WelcomeSettings.toWelcomeTitles(sector: SectorSettings, messages: MessageSettings): WelcomeTitles {
    val placeholders = TagResolver.resolver(
        Placeholder.unparsed("sector", sector.name),
        Placeholder.component("type", (messages.sectorTypes[sector.type] ?: sector.type.name).toComponent()),
    )
    return WelcomeTitles(join = join.toTitle(placeholders), transfer = transfer.toTitle(placeholders))
}

private fun TitleSettings.toTitle(placeholders: TagResolver): Title =
    Title.title(title.toComponent(placeholders), subtitle.toComponent(placeholders))

fun formatMspt(mspt: Double): String = "%.1f".format(Locale.ROOT, mspt)
