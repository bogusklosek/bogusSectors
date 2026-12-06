package dev.klosek.sectors.paper.infra.paper.adapter

import dev.klosek.sectors.common.sector.*
import dev.klosek.sectors.common.types.BinaryData
import dev.klosek.sectors.paper.application.service.PlayerDataStore
import dev.klosek.sectors.paper.domain.repository.PlayerStateGateway
import dev.klosek.sectors.paper.infra.paper.listener.AdvancementAnnouncementListener
import dev.klosek.sectors.paper.domain.exception.PlayerNotOnlineException
import dev.klosek.sectors.paper.infra.paper.listener.SilentDeaths
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.key.Key
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.World
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.bukkit.potion.PotionEffect
import org.bukkit.util.Vector
import java.util.UUID

class PaperPlayerStateAdapter(
    private val plugin: Plugin,
    private val sectorId: String,
    private val world: World,
    private val worldType: WorldType,
    private val bounds: SectorBounds,
    private val remoteRespawnPoints: RemoteRespawnPoints,
    private val playerData: PlayerDataStore,
    private val advancementAnnouncements: AdvancementAnnouncementListener,
    private val silentDeaths: SilentDeaths,
) : PlayerStateGateway {

    override fun capture(playerId: UUID): PlayerState = readState(onlinePlayer(playerId))

    override fun apply(state: PlayerState) {
        writeState(onlinePlayer(state.uuid), state)
    }

    private fun onlinePlayer(playerId: UUID): Player {
        check(plugin.server.isPrimaryThread) {
            "Player state operations must run on the server thread"
        }

        return plugin.server.getPlayer(playerId)
            ?: throw PlayerNotOnlineException(playerId)
    }

    private fun readState(player: Player): PlayerState {
        return PlayerState(
            uuid = player.uniqueId,
            lastSector = sectorId,
            name = player.name,

            inventoryData = BinaryData(
                ItemStack.serializeItemsAsBytes(
                    player.inventory.contents
                )
            ),
            enderChestData = BinaryData(
                ItemStack.serializeItemsAsBytes(
                    player.enderChest.contents
                )
            ),
            heldSlot = player.inventory.heldItemSlot,

            effects = captureEffects(player),
            attributes = captureAttributes(player),
            itemCooldowns = captureCooldowns(player),

            health = SectorPlayerHealth(
                current = player.health,
                absorption = player.absorptionAmount,
                noDamageTicks = player.noDamageTicks,
                maximumNoDamageTicks = player.maximumNoDamageTicks,
                lastDamage = player.lastDamage,
            ),

            hunger = SectorPlayerHunger(
                foodLevel = player.foodLevel,
                saturation = player.saturation,
                exhaustion = player.exhaustion,
            ),

            air = SectorPlayerAir(
                remaining = player.remainingAir,
                maximum = player.maximumAir,
            ),

            experience = SectorPlayerExperience(
                level = player.level,
                progress = player.exp,
                totalExperience = player.totalExperience,
            ),

            movement = SectorPlayerMovement(
                allowFlight = player.allowFlight,
                flying = player.isFlying,
                gliding = player.isGliding,

                flySpeed = player.flySpeed,
                walkSpeed = player.walkSpeed,

                fallDistance = player.fallDistance,
                velocity = SectorPlayerVelocity(
                    x = player.velocity.x,
                    y = player.velocity.y,
                    z = player.velocity.z,
                ),
            ),

            gameMode = SectorPlayerGameMode.valueOf(
                player.gameMode.name
            ),

            fireTicks = player.fireTicks,
            freezeTicks = player.freezeTicks,
            respawnPoint = captureRespawnPoint(player),
            seenCredits = player.hasSeenWinScreen(),
            extensions = playerData.capture(player.uniqueId),
            progress = SectorPlayerProgress(
                advancements = captureAdvancements(player),
                statistics = captureStatistics(player),
            ),
        )
    }

    private fun writeState(
        player: Player,
        state: PlayerState,
    ) {
        val inventory = ItemStack.deserializeItemsFromBytes(
            state.inventoryData.value
        )

        val enderChest = ItemStack.deserializeItemsFromBytes(
            state.enderChestData.value
        )

        require(inventory.size == player.inventory.size) {
            "Invalid player inventory size"
        }

        require(enderChest.size == player.enderChest.size) {
            "Invalid ender chest size"
        }

        require(state.heldSlot in 0..8) {
            "Invalid held slot: ${state.heldSlot}"
        }

        // First, so the inventory and experience applied below replace any reward the awarded advancements give.
        state.progress?.let { applyAdvancements(player, it.advancements) }

        player.gameMode = GameMode.valueOf(state.gameMode.name)

        clearCooldowns(player)

        player.inventory.setContents(inventory)
        player.enderChest.setContents(enderChest)
        player.inventory.heldItemSlot = state.heldSlot

        applyAttributes(player, state.attributes)
        applyEffects(player, state.effects)
        applyCooldowns(player, state.itemCooldowns)

        applyHealth(player, state.health)
        applyHunger(player, state.hunger)
        applyAir(player, state.air)
        applyExperience(player, state.experience)

        player.fireTicks = state.fireTicks
        player.freezeTicks = state.freezeTicks
        player.setHasSeenWinScreen(state.seenCredits)

        applyMovement(player, state.movement)
        applyRespawnPoint(player = player, point = state.respawnPoint)

        // Last, because a death on apply would count in DEATHS and reset TIME_SINCE_DEATH.
        state.progress?.let { applyStatistics(player, it.statistics) }
    }

    private fun captureEffects(
        player: Player,
    ): List<SectorPlayerEffect> {
        return player.activePotionEffects.map { effect ->
            SectorPlayerEffect(
                type = effect.type.key.toString(),
                duration = effect.duration,
                amplifier = effect.amplifier,
                ambient = effect.isAmbient,
                particles = effect.hasParticles(),
                icon = effect.hasIcon(),
            )
        }
    }

    private fun applyEffects(
        player: Player,
        effects: List<SectorPlayerEffect>,
    ) {
        player.activePotionEffects.forEach { effect ->
            player.removePotionEffect(effect.type)
        }

        effects.forEach { effect ->
            val key = parseKey(effect.type)
            val type = Registry.MOB_EFFECT.get(key)
                ?: return@forEach

            player.addPotionEffect(
                PotionEffect(
                    type,
                    effect.duration,
                    effect.amplifier,
                    effect.ambient,
                    effect.particles,
                    effect.icon,
                )
            )
        }
    }

    private fun captureAttributes(
        player: Player,
    ): Map<String, Double> {
        return Registry.ATTRIBUTE.mapNotNull { attribute ->
            val instance = player.getAttribute(attribute)
                ?: return@mapNotNull null

            attribute.key.toString() to instance.baseValue
        }.toMap()
    }

    private fun applyAttributes(
        player: Player,
        attributes: Map<String, Double>,
    ) {
        attributes.forEach { (type, value) ->
            val attribute = Registry.ATTRIBUTE.get(parseKey(type))
                ?: return@forEach

            val instance = player.getAttribute(attribute)
                ?: return@forEach

            instance.baseValue = value
        }
    }

    private fun captureCooldowns(
        player: Player,
    ): List<SectorPlayerItemCooldown> {
        return cooldownKeys(player).mapNotNull { type ->
            val ticks = player.getCooldown(type)

            if (ticks <= 0) {
                return@mapNotNull null
            }

            SectorPlayerItemCooldown(
                type = type.asString(),
                remainingTicks = ticks,
            )
        }.toList()
    }

    private fun clearCooldowns(player: Player) {
        cooldownKeys(player).forEach { key ->
            if (player.getCooldown(key) > 0) {
                player.setCooldown(key, 0)
            }
        }
    }

    private fun applyCooldowns(
        player: Player,
        cooldowns: List<SectorPlayerItemCooldown>,
    ) {
        cooldowns.forEach { cooldown ->
            player.setCooldown(
                Key.key(cooldown.type),
                cooldown.remainingTicks.coerceAtLeast(0),
            )
        }
    }

    // A cooldown can outlive the last item of its type, so every item type is checked, not only the ones held.
    private fun cooldownKeys(player: Player): Sequence<Key> {
        val groups = buildSet {
            val items = player.inventory.contents.asSequence() +
                    player.enderChest.contents.asSequence()

            items.filterNotNull().forEach { item ->
                if (item.type.isAir) {
                    return@forEach
                }

                val group = item
                    .getData(DataComponentTypes.USE_COOLDOWN)
                    ?.cooldownGroup()

                if (group != null) {
                    add(group)
                }
            }
        }

        return MATERIAL_COOLDOWN_KEYS.asSequence() + groups.asSequence()
    }

    private fun applyHealth(
        player: Player,
        health: SectorPlayerHealth,
    ) {
        val maximumHealth = checkNotNull(player.getAttribute(Attribute.MAX_HEALTH)) {
            "Player ${player.uniqueId} has no max health attribute"
        }.value

        if (health.current <= 0.0) {
            // Captured while dead: the death is applied silently, so no second death message or drops.
            if (!player.isDead) silentDeaths.kill(player)
        } else {
            player.health = health.current.coerceAtMost(maximumHealth)
        }

        player.absorptionAmount = health.absorption

        player.maximumNoDamageTicks = health.maximumNoDamageTicks
        player.noDamageTicks = health.noDamageTicks
        player.lastDamage = health.lastDamage
    }

    private fun applyHunger(
        player: Player,
        hunger: SectorPlayerHunger,
    ) {
        player.foodLevel = hunger.foodLevel
        player.saturation = hunger.saturation
        player.exhaustion = hunger.exhaustion
    }

    private fun applyAir(
        player: Player,
        air: SectorPlayerAir,
    ) {
        player.maximumAir = air.maximum
        player.remainingAir = air.remaining
    }

    private fun applyExperience(
        player: Player,
        experience: SectorPlayerExperience,
    ) {
        player.totalExperience = experience.totalExperience
        player.level = experience.level
        player.exp = experience.progress
    }

    private fun applyMovement(
        player: Player,
        movement: SectorPlayerMovement,
    ) {
        player.flySpeed = movement.flySpeed
        player.walkSpeed = movement.walkSpeed

        player.allowFlight = movement.allowFlight
        player.isFlying = movement.allowFlight && movement.flying
        player.isGliding = movement.gliding

        player.fallDistance = movement.fallDistance

        player.velocity = Vector(
            movement.velocity.x,
            movement.velocity.y,
            movement.velocity.z,
        )
    }

    private fun captureRespawnPoint(player: Player): SectorRespawnPoint? {
        val location = player.getRespawnLocation(false)?.takeIf { it.world === world }
            ?: return remoteRespawnPoints.get(player.uniqueId)
        return SectorRespawnPoint(x = location.x, y = location.y, z = location.z, yaw = location.yaw, world = worldType)
    }

    // The server drops a respawn point it cannot find in its worlds, so one on another sector is kept in remoteRespawnPoints.
    private fun applyRespawnPoint(player: Player, point: SectorRespawnPoint?) {
        val location = point?.takeIf { it.world == worldType }?.let { Location(world, it.x, it.y, it.z, it.yaw, 0f) }
        if (location != null && bounds.contains(blockX = location.blockX, blockZ = location.blockZ)) {
            player.setRespawnLocation(location, false)
            remoteRespawnPoints.forget(player.uniqueId)
            return
        }
        player.setRespawnLocation(null, false)
        remoteRespawnPoints.set(playerId = player.uniqueId, point = point)
    }

    private fun parseKey(value: String): NamespacedKey {
        return requireNotNull(NamespacedKey.fromString(value)) {
            "Invalid namespaced key: $value"
        }
    }

    private fun captureAdvancements(player: Player): List<SectorPlayerAdvancement> {
        return plugin.server.advancementIterator().asSequence().mapNotNull { advancement ->
            val awarded = player.getAdvancementProgress(advancement).awardedCriteria

            if (awarded.isEmpty()) {
                return@mapNotNull null
            }

            SectorPlayerAdvancement(
                key = advancement.key.toString(),
                awardedCriteria = awarded.toList(),
            )
        }.toList()
    }

    // Awards what the state has and the player lacks, and revokes the rest; an advancement the server does not know is skipped.
    private fun applyAdvancements(
        player: Player,
        advancements: List<SectorPlayerAdvancement>,
    ) {
        val stored = advancements.associate { it.key to it.awardedCriteria.toSet() }

        advancementAnnouncements.withoutAnnouncements(player) {
            plugin.server.advancementIterator().forEach { advancement ->
                val progress = player.getAdvancementProgress(advancement)
                val wanted = stored[advancement.key.toString()].orEmpty()
                val current = progress.awardedCriteria.toSet()

                (wanted - current).forEach { progress.awardCriteria(it) }
                (current - wanted).forEach { progress.revokeCriteria(it) }
            }
        }
    }

    private fun captureStatistics(player: Player): List<SectorPlayerStatistic> {
        return STATISTIC_SLOTS.mapNotNull { slot ->
            val value = slot.read(player)

            if (value == 0) {
                return@mapNotNull null
            }

            SectorPlayerStatistic(
                statistic = slot.key.statistic,
                qualifier = slot.key.qualifier,
                value = value,
            )
        }
    }

    // A statistic the state lacks is set to 0, and one the server does not know is never visited.
    private fun applyStatistics(
        player: Player,
        statistics: List<SectorPlayerStatistic>,
    ) {
        val stored = statistics.associate { StatisticKey(statistic = it.statistic, qualifier = it.qualifier) to it.value }

        STATISTIC_SLOTS.forEach { slot ->
            val value = (stored[slot.key] ?: 0).coerceAtLeast(0)

            if (slot.read(player) != value) {
                slot.write(player, value)
            }
        }
    }

    private companion object {

        // Keys built once, so a capture does not parse about 1500 strings.
        val MATERIAL_COOLDOWN_KEYS: List<Key> by lazy {
            Material.entries
                .asSequence()
                .filter { !it.isLegacy && it.isItem && !it.isAir }
                .map<Material, Key> { it.key }
                .toList()
        }

        val STATISTIC_SLOTS: List<StatisticSlot> by lazy { StatisticSlot.all() }
    }
}
