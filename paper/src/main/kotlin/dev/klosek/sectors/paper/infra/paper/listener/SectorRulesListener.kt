package dev.klosek.sectors.paper.infra.paper.listener

import dev.klosek.sectors.paper.domain.model.SectorRule
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockBurnEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.BlockIgniteEvent
import org.bukkit.event.block.BlockIgniteEvent.IgniteCause
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.block.LeavesDecayEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDamageEvent.DamageCause
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.player.PlayerBucketEmptyEvent
import org.bukkit.event.player.PlayerBucketFillEvent
import org.bukkit.event.player.PlayerDropItemEvent

/** Stops what the sector rules forbid here. The rules that have a vanilla gamerule are set on the world at startup instead. */
class SectorRulesListener(
    private val cancelledRules: Set<SectorRule>,
) : Listener {

    @EventHandler
    fun onBlockPlace(event: BlockPlaceEvent): Unit = cancelIf(rule = SectorRule.BLOCK_PLACE, event = event)

    // Pouring water or lava builds as much as placing a block does.
    @EventHandler
    fun onBucketEmpty(event: PlayerBucketEmptyEvent): Unit = cancelIf(rule = SectorRule.BLOCK_PLACE, event = event)

    @EventHandler
    fun onBlockBreak(event: BlockBreakEvent): Unit = cancelIf(rule = SectorRule.BLOCK_BREAK, event = event)

    @EventHandler
    fun onBucketFill(event: PlayerBucketFillEvent): Unit = cancelIf(rule = SectorRule.BLOCK_BREAK, event = event)

    // Emptying the block list keeps the explosion and its damage, which EXPLOSION_DAMAGE governs on its own.
    @EventHandler
    fun onEntityExplode(event: EntityExplodeEvent): Unit {
        if (SectorRule.EXPLOSION_BLOCK in cancelledRules) event.blockList().clear()
    }

    @EventHandler
    fun onBlockExplode(event: BlockExplodeEvent): Unit {
        if (SectorRule.EXPLOSION_BLOCK in cancelledRules) event.blockList().clear()
    }

    @EventHandler
    fun onPlayerDamage(event: EntityDamageEvent): Unit {
        if (event.entity !is Player) return
        when (event.cause) {
            DamageCause.VOID -> cancelIf(rule = SectorRule.VOID_DAMAGE, event = event)
            DamageCause.BLOCK_EXPLOSION, DamageCause.ENTITY_EXPLOSION -> cancelIf(rule = SectorRule.EXPLOSION_DAMAGE, event = event)
            else -> Unit
        }
    }

    @EventHandler
    fun onFireIgnite(event: BlockIgniteEvent): Unit {
        if (event.cause == IgniteCause.SPREAD || event.cause == IgniteCause.LAVA) cancelIf(rule = SectorRule.FIRE_SPREAD, event = event)
    }

    @EventHandler
    fun onBlockBurn(event: BlockBurnEvent): Unit = cancelIf(rule = SectorRule.FIRE_SPREAD, event = event)

    @EventHandler
    fun onDropItem(event: PlayerDropItemEvent): Unit = cancelIf(rule = SectorRule.ITEM_DROP, event = event)

    @EventHandler
    fun onPickupItem(event: EntityPickupItemEvent): Unit {
        if (event.entity is Player) cancelIf(rule = SectorRule.ITEM_PICKUP, event = event)
    }

    @EventHandler
    fun onLeavesDecay(event: LeavesDecayEvent): Unit = cancelIf(rule = SectorRule.LEAF_DECAY, event = event)

    private fun cancelIf(rule: SectorRule, event: Cancellable): Unit {
        if (rule in cancelledRules) event.isCancelled = true
    }
}
