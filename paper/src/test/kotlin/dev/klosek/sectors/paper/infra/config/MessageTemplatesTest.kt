package dev.klosek.sectors.paper.infra.config

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorInfo
import dev.klosek.sectors.common.sector.SectorStatus
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import kotlin.test.Test
import kotlin.test.assertEquals

class MessageTemplatesTest {
    private val sector = SectorInfo(
        id = "east",
        name = "<red>East",
        type = SectorType.SPAWN,
        world = WorldType.NETHER,
        bounds = SectorBounds(minX = 0, minZ = 0, maxX = 150, maxZ = 150),
        spawnPoint = SpawnPoint(x = 0, y = 64, z = 0, yaw = 0, pitch = 0),
        status = SectorStatus.FULL,
        onlinePlayers = 7,
        maxPlayers = 100,
        mspt = 22.46,
    )

    @Test
    fun sectorPlaceholdersFillTheTemplate() {
        val template = "{name} ({id}) {type}/{world} {status} {players}/{max_players} {mspt} ms {load}%"

        val rendered = template.toComponent(MessageSettings().sectorPlaceholders(sector))

        assertEquals(expected = "<red>East (east) Spawn/Nether Pełny 7/100 22.5 ms 45%", actual = rendered.plain())
    }

    @Test
    fun missingLabelFallsBackToTheEnumName() {
        val messages = MessageSettings(statuses = emptyMap())

        assertEquals(expected = "FULL", actual = "{status}".toComponent(messages.sectorPlaceholders(sector)).plain())
    }

    private fun Component.plain(): String = PlainTextComponentSerializer.plainText().serialize(this)
}
