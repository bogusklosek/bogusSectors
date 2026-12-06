package dev.klosek.sectors.backend.infra.persistence.mapper

import dev.klosek.sectors.backend.infra.persistence.document.AdvancementDocument
import dev.klosek.sectors.backend.infra.persistence.document.AirDocument
import dev.klosek.sectors.backend.infra.persistence.document.AttributeDocument
import dev.klosek.sectors.backend.infra.persistence.document.EffectDocument
import dev.klosek.sectors.backend.infra.persistence.document.ExperienceDocument
import dev.klosek.sectors.backend.infra.persistence.document.ExtensionDocument
import dev.klosek.sectors.backend.infra.persistence.document.HealthDocument
import dev.klosek.sectors.backend.infra.persistence.document.HungerDocument
import dev.klosek.sectors.backend.infra.persistence.document.ItemCooldownDocument
import dev.klosek.sectors.backend.infra.persistence.document.MovementDocument
import dev.klosek.sectors.backend.infra.persistence.document.PlayerStateDocument
import dev.klosek.sectors.backend.infra.persistence.document.ProgressDocument
import dev.klosek.sectors.backend.infra.persistence.document.RespawnPointDocument
import dev.klosek.sectors.backend.infra.persistence.document.StatisticDocument
import dev.klosek.sectors.backend.infra.persistence.document.VelocityDocument
import dev.klosek.sectors.common.sector.PlayerState
import dev.klosek.sectors.common.sector.SectorPlayerAdvancement
import dev.klosek.sectors.common.sector.SectorPlayerAir
import dev.klosek.sectors.common.sector.SectorPlayerEffect
import dev.klosek.sectors.common.sector.SectorPlayerExperience
import dev.klosek.sectors.common.sector.SectorPlayerGameMode
import dev.klosek.sectors.common.sector.SectorPlayerHealth
import dev.klosek.sectors.common.sector.SectorPlayerHunger
import dev.klosek.sectors.common.sector.SectorPlayerItemCooldown
import dev.klosek.sectors.common.sector.SectorPlayerMovement
import dev.klosek.sectors.common.sector.SectorPlayerProgress
import dev.klosek.sectors.common.sector.SectorPlayerStatistic
import dev.klosek.sectors.common.sector.SectorPlayerVelocity
import dev.klosek.sectors.common.sector.SectorRespawnPoint
import dev.klosek.sectors.common.sector.WorldType
import dev.klosek.sectors.common.types.BinaryData

fun PlayerState.toDocument(): PlayerStateDocument =
    PlayerStateDocument(
        id = uuid,
        lastSector = lastSector,
        name = name,
        inventoryData = inventoryData.value,
        enderChestData = enderChestData.value,
        heldSlot = heldSlot,
        effects = effects.map { effect -> effect.toDocument() },
        attributes = attributes.map { (key, value) -> AttributeDocument(key = key, value = value) },
        itemCooldowns = itemCooldowns.map { cooldown -> cooldown.toDocument() },
        health = health.toDocument(),
        hunger = hunger.toDocument(),
        air = air.toDocument(),
        experience = experience.toDocument(),
        movement = movement.toDocument(),
        gameMode = gameMode.name,
        fireTicks = fireTicks,
        freezeTicks = freezeTicks,
        respawnPoint = respawnPoint?.toDocument(),
        seenCredits = seenCredits,
        extensions = extensions.map { (key, data) -> ExtensionDocument(key = key, data = data.value) },
        progress = progress?.toDocument(),
    )

fun PlayerStateDocument.toPlayerState(): PlayerState =
    PlayerState(
        uuid = id,
        lastSector = lastSector,
        name = name,
        inventoryData = BinaryData(inventoryData),
        enderChestData = BinaryData(enderChestData),
        heldSlot = heldSlot,
        effects = effects.map { effect -> effect.toModel() },
        attributes = attributes.associate { attribute -> attribute.key to attribute.value },
        itemCooldowns = itemCooldowns.map { cooldown -> cooldown.toModel() },
        health = health.toModel(),
        hunger = hunger.toModel(),
        air = air.toModel(),
        experience = experience.toModel(),
        movement = movement.toModel(),
        gameMode = SectorPlayerGameMode.valueOf(gameMode),
        fireTicks = fireTicks,
        freezeTicks = freezeTicks,
        respawnPoint = respawnPoint?.toModel(),
        seenCredits = seenCredits == true,
        // Null in documents saved before plugins could attach data.
        extensions = extensions.orEmpty().associate { extension -> extension.key to BinaryData(extension.data) },
        // Null in documents saved before progress was synced, which must stay null: an empty progress would wipe the player's local one.
        progress = progress?.toModel(),
    )

private fun SectorPlayerEffect.toDocument(): EffectDocument =
    EffectDocument(
        type = type,
        duration = duration,
        amplifier = amplifier,
        ambient = ambient,
        particles = particles,
        icon = icon,
    )

private fun EffectDocument.toModel(): SectorPlayerEffect =
    SectorPlayerEffect(
        type = type,
        duration = duration,
        amplifier = amplifier,
        ambient = ambient,
        particles = particles,
        icon = icon,
    )

private fun SectorPlayerProgress.toDocument(): ProgressDocument =
    ProgressDocument(
        advancements = advancements.map { advancement -> advancement.toDocument() },
        statistics = statistics.map { statistic -> statistic.toDocument() },
    )

private fun ProgressDocument.toModel(): SectorPlayerProgress =
    SectorPlayerProgress(
        advancements = advancements.map { advancement -> advancement.toModel() },
        statistics = statistics.map { statistic -> statistic.toModel() },
    )

private fun SectorPlayerAdvancement.toDocument(): AdvancementDocument =
    AdvancementDocument(key = key, awardedCriteria = awardedCriteria)

private fun AdvancementDocument.toModel(): SectorPlayerAdvancement =
    SectorPlayerAdvancement(key = key, awardedCriteria = awardedCriteria)

private fun SectorPlayerStatistic.toDocument(): StatisticDocument =
    StatisticDocument(statistic = statistic, qualifier = qualifier, value = value)

private fun StatisticDocument.toModel(): SectorPlayerStatistic =
    SectorPlayerStatistic(statistic = statistic, qualifier = qualifier, value = value)

private fun SectorPlayerItemCooldown.toDocument(): ItemCooldownDocument =
    ItemCooldownDocument(type = type, remainingTicks = remainingTicks)

private fun ItemCooldownDocument.toModel(): SectorPlayerItemCooldown =
    SectorPlayerItemCooldown(type = type, remainingTicks = remainingTicks)

private fun SectorPlayerHealth.toDocument(): HealthDocument =
    HealthDocument(
        current = current,
        absorption = absorption,
        noDamageTicks = noDamageTicks,
        maximumNoDamageTicks = maximumNoDamageTicks,
        lastDamage = lastDamage,
    )

private fun HealthDocument.toModel(): SectorPlayerHealth =
    SectorPlayerHealth(
        current = current,
        absorption = absorption,
        noDamageTicks = noDamageTicks,
        maximumNoDamageTicks = maximumNoDamageTicks,
        lastDamage = lastDamage,
    )

private fun SectorPlayerHunger.toDocument(): HungerDocument =
    HungerDocument(foodLevel = foodLevel, saturation = saturation, exhaustion = exhaustion)

private fun HungerDocument.toModel(): SectorPlayerHunger =
    SectorPlayerHunger(foodLevel = foodLevel, saturation = saturation, exhaustion = exhaustion)

private fun SectorPlayerAir.toDocument(): AirDocument = AirDocument(remaining = remaining, maximum = maximum)

private fun AirDocument.toModel(): SectorPlayerAir = SectorPlayerAir(remaining = remaining, maximum = maximum)

private fun SectorPlayerExperience.toDocument(): ExperienceDocument =
    ExperienceDocument(level = level, progress = progress, totalExperience = totalExperience)

private fun ExperienceDocument.toModel(): SectorPlayerExperience =
    SectorPlayerExperience(level = level, progress = progress, totalExperience = totalExperience)

private fun SectorPlayerMovement.toDocument(): MovementDocument =
    MovementDocument(
        allowFlight = allowFlight,
        flying = flying,
        gliding = gliding,
        flySpeed = flySpeed,
        walkSpeed = walkSpeed,
        fallDistance = fallDistance,
        velocity = velocity.toDocument(),
    )

private fun MovementDocument.toModel(): SectorPlayerMovement =
    SectorPlayerMovement(
        allowFlight = allowFlight,
        flying = flying,
        gliding = gliding,
        flySpeed = flySpeed,
        walkSpeed = walkSpeed,
        fallDistance = fallDistance,
        velocity = velocity.toModel(),
    )

private fun SectorPlayerVelocity.toDocument(): VelocityDocument = VelocityDocument(x = x, y = y, z = z)

private fun VelocityDocument.toModel(): SectorPlayerVelocity = SectorPlayerVelocity(x = x, y = y, z = z)

private fun SectorRespawnPoint.toDocument(): RespawnPointDocument =
    RespawnPointDocument(x = x, y = y, z = z, yaw = yaw, world = world.name)

// Null in documents saved before the nether and the End had sectors.
private fun RespawnPointDocument.toModel(): SectorRespawnPoint =
    SectorRespawnPoint(x = x, y = y, z = z, yaw = yaw, world = world?.let(WorldType::valueOf) ?: WorldType.OVERWORLD)
