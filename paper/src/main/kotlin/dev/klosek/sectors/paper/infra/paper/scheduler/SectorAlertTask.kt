package dev.klosek.sectors.paper.infra.paper.scheduler

import dev.klosek.sectors.paper.application.service.SectorAnomalyDetector
import dev.klosek.sectors.paper.domain.model.SectorAnomaly
import dev.klosek.sectors.paper.domain.model.SectorAnomalyType
import dev.klosek.sectors.paper.domain.repository.SectorDirectoryGateway
import dev.klosek.sectors.paper.infra.config.MessageSettings
import dev.klosek.sectors.paper.infra.config.SectorAlertSettings
import dev.klosek.sectors.paper.infra.config.sectorPlaceholders
import dev.klosek.sectors.paper.infra.config.toComponent
import net.kyori.adventure.text.Component
import org.bukkit.Server
import java.util.concurrent.Executor

private const val ALERTS_PERMISSION = "sectors.alerts"

/** Tells the online admins about the sector anomalies that started since the previous run. */
class SectorAlertTask(
    private val directory: SectorDirectoryGateway,
    private val detector: SectorAnomalyDetector,
    private val settings: SectorAlertSettings,
    private val messages: MessageSettings,
    private val server: Server,
    private val serverThread: Executor,
) : Runnable {

    // A failed request skips the check, so a backend outage does not report every sector offline.
    override fun run(): Unit {
        directory.activeSectors().thenAcceptAsync({ sectors -> alert(detector.newAnomalies(sectors)) }, serverThread)
    }

    private fun alert(anomalies: List<SectorAnomaly>): Unit {
        if (anomalies.isEmpty()) return
        val alerts = anomalies.map { it.toAlert() }
        for (player in server.onlinePlayers) {
            if (player.hasPermission(ALERTS_PERMISSION)) alerts.forEach { player.sendMessage(it) }
        }
    }

    private fun SectorAnomaly.toAlert(): Component {
        val template = when (type) {
            SectorAnomalyType.HIGH_MSPT -> settings.highMspt
            SectorAnomalyType.FULL -> settings.full
            SectorAnomalyType.OFFLINE -> settings.offline
        }
        return template.toComponent(messages.sectorPlaceholders(sector))
    }
}
