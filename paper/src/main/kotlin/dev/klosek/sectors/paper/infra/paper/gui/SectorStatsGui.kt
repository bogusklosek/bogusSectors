package dev.klosek.sectors.paper.infra.paper.gui

import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.paper.infra.config.ItemSettings
import dev.klosek.sectors.paper.infra.config.MessageSettings
import dev.klosek.sectors.paper.infra.config.StatsGuiSettings
import dev.klosek.sectors.paper.infra.config.formatMspt
import dev.klosek.sectors.paper.infra.config.materialOf
import dev.klosek.sectors.paper.infra.config.sectorPlaceholders
import dev.klosek.sectors.paper.infra.config.toComponent
import dev.triumphteam.gui.guis.Gui
import dev.triumphteam.gui.guis.GuiItem
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

private const val SLOTS_PER_ROW = 9
private const val PREVIOUS_PAGE_COLUMN = 4
private const val SUMMARY_COLUMN = 5
private const val NEXT_PAGE_COLUMN = 6

/** Pages through the active sectors' stats; the last row holds the page buttons and a summary of all sectors. Server thread only. */
class SectorStatsGui(
    private val settings: StatsGuiSettings,
    private val messages: MessageSettings,
) {
    // Resolved up front, so a wrong material name stops the plugin at startup instead of failing the command.
    private val title = settings.title.toComponent()
    private val healthyMaterial = materialOf(settings.healthyMaterial)
    private val warningMaterial = materialOf(settings.warningMaterial)
    private val criticalMaterial = materialOf(settings.criticalMaterial)
    private val summaryMaterial = materialOf(settings.summary.material)
    private val previousPage = settings.previousPage.toItem()
    private val nextPage = settings.nextPage.toItem()
    private val filler = ItemStack.of(materialOf(settings.filler)).apply { editMeta { it.isHideTooltip = true } }

    fun open(player: Player, sectors: List<SectorInfo>): Unit {
        val rows = settings.rows
        val gui = Gui.paginated()
            .title(title)
            .rows(rows)
            .pageSize((rows - 1) * SLOTS_PER_ROW)
            // Triumph's own provider flattens the title to legacy text; Paper takes the Component as it is.
            .inventory { inventoryTitle, holder, size -> Bukkit.createInventory(holder, size, inventoryTitle) }
            .disableAllInteractions()
            .create()
        gui.setItem(rows, PREVIOUS_PAGE_COLUMN, GuiItem(previousPage) { gui.previous() })
        gui.setItem(rows, SUMMARY_COLUMN, GuiItem(summaryItem(sectors)))
        gui.setItem(rows, NEXT_PAGE_COLUMN, GuiItem(nextPage) { gui.next() })
        gui.filler.fillBottom(GuiItem(filler))
        sectors.sortedBy { it.name }.forEach { gui.addItem(GuiItem(sectorItem(it))) }
        gui.open(player)
    }

    private fun sectorItem(sector: SectorInfo): ItemStack {
        val placeholders = messages.sectorPlaceholders(sector)
        return item(
            material = materialFor(sector.mspt),
            name = settings.sectorName.toComponent(placeholders),
            lore = settings.sectorLore.map { it.toComponent(placeholders) },
        )
    }

    private fun summaryItem(sectors: List<SectorInfo>): ItemStack {
        val averageMspt = if (sectors.isEmpty()) 0.0 else sectors.sumOf { it.mspt } / sectors.size
        val placeholders = TagResolver.resolver(
            Placeholder.unparsed("sectors", sectors.size.toString()),
            Placeholder.unparsed("players", sectors.sumOf { it.onlinePlayers }.toString()),
            Placeholder.unparsed("max_players", sectors.sumOf { it.maxPlayers }.toString()),
            Placeholder.unparsed("mspt", formatMspt(averageMspt)),
        )
        return item(
            material = summaryMaterial,
            name = settings.summary.name.toComponent(placeholders),
            lore = settings.summary.lore.map { it.toComponent(placeholders) },
        )
    }

    private fun materialFor(mspt: Double): Material =
        when {
            mspt >= settings.criticalMspt -> criticalMaterial
            mspt >= settings.warningMspt -> warningMaterial
            else -> healthyMaterial
        }
}

private fun ItemSettings.toItem(): ItemStack =
    item(material = materialOf(material), name = name.toComponent(), lore = lore.map { it.toComponent() })

private fun item(material: Material, name: Component, lore: List<Component>): ItemStack =
    ItemStack.of(material).apply {
        editMeta { meta ->
            meta.displayName(name.withoutItalic())
            meta.lore(lore.map { it.withoutItalic() })
        }
    }

// Item names and lore are italic unless the text says otherwise.
private fun Component.withoutItalic(): Component = decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
