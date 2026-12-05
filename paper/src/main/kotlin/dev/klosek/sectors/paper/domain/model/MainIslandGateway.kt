package dev.klosek.sectors.paper.domain.model

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private const val GATEWAY_COUNT = 20
private const val GATEWAY_DISTANCE = 96.0

/** The block column of one of the 20 gateways vanilla spawns 96 blocks around the main End island, one per dragon fight. */
data class MainIslandGateway(val x: Int, val z: Int) {
    companion object {
        const val Y: Int = 75

        /** The gateway in the direction of ([x], [z]) from the island centre, the one a gateway out there leads back to. */
        fun toward(x: Double, z: Double): MainIslandGateway {
            val index = Math.floorMod((atan2(y = z, x = x) * GATEWAY_COUNT / (2 * PI)).roundToInt(), GATEWAY_COUNT)
            // Vanilla's own formula, so the rounding lands on the same blocks.
            val angle = 2.0 * (-PI + 0.15707963267948966 * index)
            return MainIslandGateway(x = floor(GATEWAY_DISTANCE * cos(angle)).toInt(), z = floor(GATEWAY_DISTANCE * sin(angle)).toInt())
        }
    }
}
