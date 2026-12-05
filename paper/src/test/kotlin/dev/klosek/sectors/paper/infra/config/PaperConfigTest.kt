package dev.klosek.sectors.paper.infra.config

import dev.klosek.paperink.core.config.ConfigManager
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaperConfigTest {

    @Test
    fun defaultConfigIsWrittenAndLoadedBack(@TempDir folder: Path) {
        ConfigManager(folder.toFile()).register<PaperConfig>("config.yml")

        val loaded = ConfigManager(folder.toFile()).register<PaperConfig>("config.yml")

        val defaults = PaperConfig()
        assertTrue(Files.exists(folder.resolve("config.yml")))
        assertEquals(expected = defaults.server, actual = loaded.server)
        assertEquals(expected = defaults.sector, actual = loaded.sector)
        assertEquals(expected = defaults.welcome, actual = loaded.welcome)
        assertEquals(expected = defaults.borderWarning, actual = loaded.borderWarning)
        assertEquals(expected = defaults.messages, actual = loaded.messages)
        assertEquals(expected = defaults.statsGui, actual = loaded.statsGui)
        assertEquals(expected = defaults.sectorAlerts, actual = loaded.sectorAlerts)
    }

    @Test
    fun editedPortIsReadBack(@TempDir folder: Path) {
        ConfigManager(folder.toFile()).register<PaperConfig>("config.yml")
        val file = folder.resolve("config.yml")
        Files.writeString(file, Files.readString(file).replace("port: 25600", "port: 25601"))

        val loaded = ConfigManager(folder.toFile()).register<PaperConfig>("config.yml")

        assertEquals(expected = 25601, actual = loaded.server.port)
    }
}
