package dev.klosek.sectors.paper.infra.config

import dev.klosek.sectors.common.connection.BackendClientSettings
import dev.klosek.sectors.common.connection.TlsSettings
import dev.klosek.sectors.common.connection.TransportType
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.sector.SpawnPoint
import dev.klosek.sectors.common.sector.WorldType
import io.netty.handler.ssl.SslProvider
import org.bukkit.World
import java.nio.file.Path
import kotlin.math.roundToInt

private val SSL_PROVIDER = SslProvider.JDK
private val TRANSPORT = TransportType.AUTO
private const val MAX_FRAME_BYTES = 1024 * 1024
private const val HANDLER_THREADS = 1
private const val MILLISECONDS_PER_TICK = 50L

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
        maxFrameBytes = MAX_FRAME_BYTES,
        connectTimeout = connectTimeout,
        handshakeTimeout = handshakeTimeout,
        requestTimeout = requestTimeout,
        pingInterval = pingInterval,
        readIdleTimeout = readIdleTimeout,
        reconnectMinDelay = reconnectMinDelay,
        reconnectMaxDelay = reconnectMaxDelay,
        handlerThreads = HANDLER_THREADS,
    )

fun ServerSettings.heartbeatPeriodTicks(): Long =
    (heartbeatInterval.inWholeMilliseconds / MILLISECONDS_PER_TICK).coerceAtLeast(1L)

fun SectorSettings.toRegisterRequest(environment: World.Environment): SectorRegisterRequest =
    SectorRegisterRequest(
        id = id,
        name = name,
        type = type,
        world = worldTypeOf(environment),
        bounds = SectorBounds(
            minX = minX,
            minZ = minZ,
            maxX = maxX,
            maxZ = maxZ,
        ),
        spawn = SpawnPoint(
            x = spawn.x.roundToInt(),
            y = spawn.y.roundToInt(),
            z = spawn.z.roundToInt(),
            yaw = spawn.yaw.roundToInt(),
            pitch = spawn.pitch.roundToInt(),
        ),
        maxPlayers = maxPlayers,
    )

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
