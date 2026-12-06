package dev.klosek.sectors.common.sector

import dev.klosek.sectors.common.types.BinaryData
import java.util.UUID

fun playerStateOf(uuid: UUID = UUID(0L, 1L), lastSector: String = "spawn"): PlayerState =
    PlayerState(
        uuid = uuid,
        lastSector = lastSector,
        name = "Steve",
        inventoryData = BinaryData(byteArrayOf(10, 0, 0, 1, 2, 3)),
        enderChestData = BinaryData(byteArrayOf(10, 0, 0, 4, 5)),
        heldSlot = 4,
        effects = listOf(
            SectorPlayerEffect(
                type = "minecraft:speed",
                duration = 600,
                amplifier = 1,
                ambient = false,
                particles = true,
                icon = true,
            ),
        ),
        attributes = mapOf("minecraft:generic.max_health" to 20.0),
        itemCooldowns = listOf(
            SectorPlayerItemCooldown(type = "minecraft:ender_pearl", remainingTicks = 140),
        ),
        health = SectorPlayerHealth(
            current = 17.5,
            absorption = 0.0,
            noDamageTicks = 0,
            maximumNoDamageTicks = 20,
            lastDamage = 2.0,
        ),
        hunger = SectorPlayerHunger(foodLevel = 16, saturation = 3.2f, exhaustion = 1.5f),
        air = SectorPlayerAir(remaining = 300, maximum = 300),
        experience = SectorPlayerExperience(level = 12, progress = 0.4f, totalExperience = 180),
        movement = SectorPlayerMovement(
            allowFlight = false,
            flying = false,
            gliding = false,
            flySpeed = 0.1f,
            walkSpeed = 0.1f,
            fallDistance = 0.0f,
            velocity = SectorPlayerVelocity(x = 0.0, y = -0.08, z = 0.0),
        ),
        gameMode = SectorPlayerGameMode.SURVIVAL,
        fireTicks = 0,
        freezeTicks = 0,
        extensions = mapOf("example:rank" to BinaryData(byteArrayOf(10, 3, 118, 105, 112))),
        progress = SectorPlayerProgress(
            advancements = listOf(
                SectorPlayerAdvancement(key = "minecraft:story/mine_stone", awardedCriteria = listOf("get_stone")),
                SectorPlayerAdvancement(key = "minecraft:adventure/kill_all_mobs", awardedCriteria = listOf("minecraft:zombie", "minecraft:creeper")),
            ),
            statistics = listOf(
                SectorPlayerStatistic(statistic = "minecraft:jump", value = 42),
                SectorPlayerStatistic(statistic = "minecraft:mine_block", qualifier = "minecraft:stone", value = 310),
                SectorPlayerStatistic(statistic = "minecraft:kill_entity", qualifier = "minecraft:zombie", value = 7),
            ),
        ),
    )
