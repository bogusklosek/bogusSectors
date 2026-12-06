package dev.klosek.sectors.paper.domain.model

import dev.klosek.sectors.common.sector.SectorBounds
import kotlin.math.absoluteValue

// A client draws the border from at most 32 chunks (512 blocks) away, so swapping borders farther out goes unseen.
// shortcut: a rectangular sector under 1112 blocks on its longer side would show the swap; widen this check before using one.
private const val PLAYER_BORDER_DISTANCE = 600.0

/** A border square; the game supports no other shape. */
data class BorderSquare(val centerX: Double, val centerZ: Double, val size: Double)

/**
 * A border is square, so on a rectangular sector the world border is flush with three edges: both edges of the longer
 * axis and the edge of the shorter axis nearer 0,0, where the sectors meet around spawn. It overhangs the fourth edge,
 * so a player near that edge is shown a border flush with it instead.
 */
class SectorBorders(bounds: SectorBounds) {
    private val size = maxOf(bounds.maxX + 1 - bounds.minX, bounds.maxZ + 1 - bounds.minZ)
    private val xAxis = BorderAxis(minEdge = bounds.minX, maxEdge = bounds.maxX + 1, size = size)
    private val zAxis = BorderAxis(minEdge = bounds.minZ, maxEdge = bounds.maxZ + 1, size = size)

    val worldBorder = BorderSquare(centerX = xAxis.innerCenter, centerZ = zAxis.innerCenter, size = size.toDouble())
    private val nearOverhungX = worldBorder.copy(centerX = xAxis.outerCenter)
    private val nearOverhungZ = worldBorder.copy(centerZ = zAxis.outerCenter)

    /** The border a player at [x], [z] should see. Runs on every move, so it only compares and returns a prepared square. */
    fun borderAt(x: Double, z: Double): BorderSquare =
        when {
            xAxis.isNearOverhungEdge(x) -> nearOverhungX
            zAxis.isNearOverhungEdge(z) -> nearOverhungZ
            else -> worldBorder
        }
}

/** One axis of a sector, between the edges at [minEdge] and [maxEdge], inside a border of [size]. */
private class BorderAxis(minEdge: Int, maxEdge: Int, size: Int) {
    private val overhangs = maxEdge - minEdge < size
    private val innerIsMin = minEdge.absoluteValue <= maxEdge.absoluteValue
    private val outerEdge = if (innerIsMin) maxEdge else minEdge

    /** The center that puts the border flush with the edge nearer 0. */
    val innerCenter = if (innerIsMin) minEdge + size / 2.0 else maxEdge - size / 2.0

    /** The center that puts the border flush with the edge farther from 0. */
    val outerCenter = if (innerIsMin) maxEdge - size / 2.0 else minEdge + size / 2.0

    fun isNearOverhungEdge(coordinate: Double): Boolean =
        overhangs && (coordinate - outerEdge).absoluteValue <= PLAYER_BORDER_DISTANCE
}
