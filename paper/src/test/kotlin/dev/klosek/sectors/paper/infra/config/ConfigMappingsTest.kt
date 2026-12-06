package dev.klosek.sectors.paper.infra.config

import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import org.bukkit.World
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ConfigMappingsTest {
    private val dataFolder: Path = Path.of("/srv/sectors/plugins/Sectors")

    @Test
    fun defaultServerSettingsMapToBackendClientSettings() {
        val settings = ServerSettings().toBackendClientSettings(dataFolder = dataFolder)

        assertEquals(expected = "127.0.0.1", actual = settings.host)
        assertEquals(expected = 25600, actual = settings.port)
    }

    @Test
    fun relativeTlsPathsResolveAgainstDataFolder() {
        val settings = ServerSettings().toBackendClientSettings(dataFolder = dataFolder)

        assertEquals(expected = Path.of("/srv/sectors/plugins/Sectors/tls/client.pem"), actual = settings.tls.certificateChain)
        assertEquals(expected = Path.of("/srv/sectors/plugins/Sectors/tls/client-key.pem"), actual = settings.tls.privateKey)
        assertEquals(expected = Path.of("/srv/sectors/plugins/Sectors/tls/ca.pem"), actual = settings.tls.trustedCertificates)
    }

    @Test
    fun absoluteTlsPathStaysUnchanged() {
        val settings = ServerSettings(
            tls = TlsPathSettings(certificateChain = "/etc/sectors/client.pem"),
        ).toBackendClientSettings(dataFolder = dataFolder)

        assertEquals(expected = Path.of("/etc/sectors/client.pem"), actual = settings.tls.certificateChain)
    }

    @Test
    fun durationsAreCarriedOver() {
        val settings = ServerSettings(
            requestTimeout = 3.seconds,
            connectTimeout = 4.seconds,
            handshakeTimeout = 6.seconds,
            pingInterval = 2.seconds,
            readIdleTimeout = 7.seconds,
            reconnectMinDelay = 200.milliseconds,
            reconnectMaxDelay = 9.seconds,
        ).toBackendClientSettings(dataFolder = dataFolder)

        assertEquals(expected = 3.seconds, actual = settings.requestTimeout)
        assertEquals(expected = 4.seconds, actual = settings.connectTimeout)
        assertEquals(expected = 6.seconds, actual = settings.handshakeTimeout)
        assertEquals(expected = 2.seconds, actual = settings.pingInterval)
        assertEquals(expected = 7.seconds, actual = settings.readIdleTimeout)
        assertEquals(expected = 200.milliseconds, actual = settings.reconnectMinDelay)
        assertEquals(expected = 9.seconds, actual = settings.reconnectMaxDelay)
    }

    @Test
    fun worldEnvironmentsMapToWorldTypes() {
        val sector = SectorSettings(type = SectorType.WORLD)

        assertEquals(expected = WorldType.OVERWORLD, actual = sector.toRegisterRequest(World.Environment.NORMAL).world)
        assertEquals(expected = WorldType.NETHER, actual = sector.toRegisterRequest(World.Environment.NETHER).world)
        assertEquals(expected = WorldType.THE_END, actual = sector.toRegisterRequest(World.Environment.THE_END).world)
    }

    @Test
    fun customEnvironmentFailsNamingTheWorld() {
        val error = assertFailsWith<IllegalArgumentException> {
            SectorSettings(world = "nether_world").toRegisterRequest(World.Environment.CUSTOM)
        }

        assertEquals(expected = "world nether_world has an unsupported environment CUSTOM", actual = error.message)
    }

    @Test
    fun spawnSectorOutsideTheOverworldFailsNamingTheKeys() {
        val error = assertFailsWith<IllegalArgumentException> {
            SectorSettings(type = SectorType.SPAWN, world = "nether_world").toRegisterRequest(World.Environment.NETHER)
        }

        assertEquals(
            expected = "sector.type is SPAWN, so sector.world must be an overworld, but 'nether_world' is NETHER",
            actual = error.message,
        )
    }

    @Test
    fun sectorAreaTooSmallForItsTriggerDistanceFailsNamingTheKeys() {
        val error = assertFailsWith<IllegalArgumentException> {
            SectorSettings(minX = 0, maxX = 14, minZ = 0, maxZ = 15, borderTriggerDistance = 7.0)
                .toRegisterRequest(World.Environment.NORMAL)
        }

        assertEquals(
            expected = "sector area is too small for sector.borderTriggerDistance 7.0: sector.minX to sector.maxX and sector.minZ to sector.maxZ must each span at least 2 * (borderTriggerDistance + 1.0) blocks",
            actual = error.message,
        )
    }

    @Test
    fun spawnIsRoundedToWholeBlocksAndDegrees() {
        val sector = SectorSettings(
            spawn = SpawnSettings(x = 10.6, y = 64.4, z = 2.4, yaw = 89.5f, pitch = -10.4f),
        )

        val request = sector.toRegisterRequest(World.Environment.NORMAL)

        assertEquals(expected = SpawnPoint(x = 11, y = 64, z = 2, yaw = 90, pitch = -10), actual = request.spawnPoint)
    }

    @Test
    fun idsBoundsAndCapacityAreCopied() {
        val sector = SectorSettings(
            id = "nether-1",
            name = "Nether 1",
            type = SectorType.WORLD,
            world = "nether_world",
            minX = -100,
            minZ = -80,
            maxX = 120,
            maxZ = 90,
            borderTriggerDistance = 4.5,
            maxPlayers = 30,
        )

        val request = sector.toRegisterRequest(World.Environment.NETHER)

        assertEquals(expected = "nether-1", actual = request.id)
        assertEquals(expected = "Nether 1", actual = request.name)
        assertEquals(expected = SectorType.WORLD, actual = request.type)
        assertEquals(expected = SectorBounds(minX = -100, minZ = -80, maxX = 120, maxZ = 90), actual = request.bounds)
        assertEquals(expected = 4.5, actual = request.borderTriggerDistance)
        assertEquals(expected = 30, actual = request.maxPlayers)
    }

    @Test
    fun heartbeatPeriodIsWholeTicksOfAtLeastOne() {
        assertEquals(expected = 20L, actual = ServerSettings(heartbeatInterval = 1.seconds).heartbeatPeriodTicks())
        assertEquals(expected = 2L, actual = ServerSettings(heartbeatInterval = 120.milliseconds).heartbeatPeriodTicks())
        assertEquals(expected = 1L, actual = ServerSettings(heartbeatInterval = 10.milliseconds).heartbeatPeriodTicks())
    }

    @Test
    fun autosaveSlotsAreWholeSecondsOfAtLeastOne() {
        assertEquals(expected = 300, actual = ServerSettings(autosaveInterval = 5.minutes).autosaveSlots())
        assertEquals(expected = 1, actual = ServerSettings(autosaveInterval = 500.milliseconds).autosaveSlots())
    }
}
