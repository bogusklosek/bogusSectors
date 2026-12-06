package dev.klosek.sectors.paper.infra.config

import dev.klosek.sectors.common.connection.BackendClientSettings
import dev.klosek.sectors.common.connection.TlsSettings
import dev.klosek.sectors.common.connection.TransportType
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SectorType
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import io.netty.handler.ssl.SslProvider
import net.kyori.adventure.bossbar.BossBar
import org.bukkit.Material
import org.bukkit.World
import java.nio.file.Path
import kotlin.math.roundToInt
import kotlin.time.Duration

private val SSL_PROVIDER = SslProvider.JDK
private val TRANSPORT = TransportType.AUTO
private const val HANDLER_THREADS = 1
internal const val MILLISECONDS_PER_TICK = 50L

fun ServerSettings.toBackendClientSettings(dataFolder: Path): BackendClientSettings =
    BackendClientSettings(
        host = host,
        port = port,
        tls = TlsSettings(
            certificateChain = dataFolder.resolve(tls.certificateChain),
            privateKey = dataFolder.resolve(tls.privateKey),
            trustedCertificates = dataFolder.resolve(tls.trustedCertificates),
        ),
        sslProvider = SSL_PROVIDER,
        transport = TRANSPORT,
        connectTimeout = connectTimeout,
        handshakeTimeout = handshakeTimeout,
        requestTimeout = requestTimeout,
        pingInterval = pingInterval,
        readIdleTimeout = readIdleTimeout,
        reconnectMinDelay = reconnectMinDelay,
        reconnectMaxDelay = reconnectMaxDelay,
        handlerThreads = HANDLER_THREADS,
    )

fun ServerSettings.heartbeatPeriodTicks(): Long = heartbeatInterval.inWholeTicks()

fun SectorAlertSettings.checkPeriodTicks(): Long = checkInterval.inWholeTicks()

/** The autosave saves one slot per second, so the players are spread over this many slots. */
fun ServerSettings.autosaveSlots(): Int = autosaveInterval.inWholeSeconds.coerceIn(minimumValue = 1L, maximumValue = Int.MAX_VALUE.toLong()).toInt()

fun SectorSettings.toRegisterRequest(environment: World.Environment): SectorRegisterRequest {
    val worldType = worldTypeOf(environment)
    val bounds = SectorBounds(
        minX = minX,
        minZ = minZ,
        maxX = maxX,
        maxZ = maxZ,
    )
    require(type != SectorType.SPAWN || worldType == WorldType.OVERWORLD) {
        "sector.type is SPAWN, so sector.world must be an overworld, but '$world' is $worldType"
    }
    require(bounds.fitsArrivalInsets(borderTriggerDistance)) {
        "sector area is too small for sector.borderTriggerDistance $borderTriggerDistance: sector.minX to sector.maxX and sector.minZ to sector.maxZ must each span at least 2 * (borderTriggerDistance + ${SectorBounds.ARRIVAL_MARGIN}) blocks"
    }
    return SectorRegisterRequest(
        id = id,
        name = name,
        type = type,
        world = worldType,
        bounds = bounds,
        borderTriggerDistance = borderTriggerDistance,
        spawnPoint = SpawnPoint(
            x = spawn.x.roundToInt(),
            y = spawn.y.roundToInt(),
            z = spawn.z.roundToInt(),
            yaw = spawn.yaw.roundToInt(),
            pitch = spawn.pitch.roundToInt(),
        ),
        maxPlayers = maxPlayers,
    )
}

fun BorderWarningSettings.bossBarColor(): BossBar.Color =
    requireNotNull(BossBar.Color.NAMES.value(bossbarColor.lowercase())) {
        "unknown boss bar color $bossbarColor, expected one of ${BossBar.Color.NAMES.keys()}"
    }

fun BorderWarningSettings.bossBarOverlay(): BossBar.Overlay =
    requireNotNull(BossBar.Overlay.NAMES.value(bossbarOverlay.lowercase())) {
        "unknown boss bar overlay $bossbarOverlay, expected one of ${BossBar.Overlay.NAMES.keys()}"
    }

fun materialOf(name: String): Material =
    requireNotNull(Material.matchMaterial(name)) { "unknown material $name" }

private fun Duration.inWholeTicks(): Long = (inWholeMilliseconds / MILLISECONDS_PER_TICK).coerceAtLeast(1L)

private fun SectorSettings.worldTypeOf(environment: World.Environment): WorldType {
    val type = when (environment) {
        World.Environment.NORMAL -> WorldType.OVERWORLD
        World.Environment.NETHER -> WorldType.NETHER
        World.Environment.THE_END -> WorldType.THE_END
        else -> null
    }
    require(type != null) { "world $world has an unsupported environment $environment" }
    return type
}
