package dev.klosek.sectors.paper.infra.paper.adapter

import org.bukkit.Material
import org.bukkit.Statistic
import org.bukkit.entity.EntityType
import org.bukkit.entity.Player

internal data class StatisticKey(val statistic: String, val qualifier: String? = null)

/** One statistic of a player that can be read and written: an untyped one, or a typed one for a single block, item or entity type. */
internal sealed interface StatisticSlot {

    val key: StatisticKey

    fun read(player: Player): Int

    fun write(player: Player, value: Int): Unit

    companion object {

        // Every statistic and qualifier pair Bukkit accepts. Keys are built here once, because a capture reads every slot.
        fun all(): List<StatisticSlot> {
            val blocks = Material.entries.filter { !it.isLegacy && !it.isAir && it.isBlock }
            val items = Material.entries.filter { !it.isLegacy && !it.isAir && it.isItem }
            // UNKNOWN has no key, so Bukkit refuses it.
            val entities = EntityType.entries.filter { it != EntityType.UNKNOWN }

            return Statistic.entries.flatMap { statistic ->
                when (statistic.type) {
                    Statistic.Type.UNTYPED -> listOf(UntypedSlot(statistic))
                    Statistic.Type.BLOCK -> blocks.map { MaterialSlot(statistic, it) }
                    Statistic.Type.ITEM -> items.map { MaterialSlot(statistic, it) }
                    Statistic.Type.ENTITY -> entities.map { EntitySlot(statistic, it) }
                }
            }
        }
    }
}

private class UntypedSlot(private val statistic: Statistic) : StatisticSlot {

    override val key: StatisticKey = StatisticKey(statistic = statistic.key.toString())

    override fun read(player: Player): Int = player.getStatistic(statistic)

    override fun write(player: Player, value: Int): Unit = player.setStatistic(statistic, value)
}

private class MaterialSlot(private val statistic: Statistic, private val material: Material) : StatisticSlot {

    override val key: StatisticKey = StatisticKey(statistic = statistic.key.toString(), qualifier = material.key.toString())

    override fun read(player: Player): Int = player.getStatistic(statistic, material)

    override fun write(player: Player, value: Int): Unit = player.setStatistic(statistic, material, value)
}

private class EntitySlot(private val statistic: Statistic, private val entityType: EntityType) : StatisticSlot {

    override val key: StatisticKey = StatisticKey(statistic = statistic.key.toString(), qualifier = entityType.key.toString())

    override fun read(player: Player): Int = player.getStatistic(statistic, entityType)

    override fun write(player: Player, value: Int): Unit = player.setStatistic(statistic, entityType, value)
}
