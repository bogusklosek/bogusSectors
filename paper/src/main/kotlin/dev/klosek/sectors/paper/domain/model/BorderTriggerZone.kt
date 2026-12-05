package dev.klosek.sectors.paper.domain.model

import dev.klosek.sectors.common.sector.SectorBounds
import kotlin.math.floor

/** The band [distance] blocks wide along each edge of [bounds]; a player moving toward an edge inside it is transferred. */
class BorderTriggerZone(private val bounds: SectorBounds, distance: Double) {
    private val west = bounds.minX + distance
    private val east = bounds.maxX + 1 - distance
    private val north = bounds.minZ + distance
    private val south = bounds.maxZ + 1 - distance

    init {
        require(distance >= 0.0) { "border trigger distance must not be negative, was $distance" }
    }

    /** 1 for a move east inside the east band, -1 for a move west inside the west band, otherwise 0. */
    fun stepX(from: Double, to: Double): Int = step(from = from, to = to, low = west, high = east)

    /** 1 for a move south inside the south band, -1 for a move north inside the north band, otherwise 0. */
    fun stepZ(from: Double, to: Double): Int = step(from = from, to = to, low = north, high = south)

    /** The x of the first block past the edge that a [stepX] of 1 or -1 moves toward. */
    fun beyondX(stepX: Int): Int = if (stepX > 0) bounds.maxX + 1 else bounds.minX - 1

    /** The z of the first block past the edge that a [stepZ] of 1 or -1 moves toward. */
    fun beyondZ(stepZ: Int): Int = if (stepZ > 0) bounds.maxZ + 1 else bounds.minZ - 1

    /** Blocks from [x], [z] to the nearest band; zero or less inside one. */
    fun blocksToNearestBand(x: Double, z: Double): Double = minOf(minOf(east - x, x - west), minOf(south - z, z - north))

    /** The nearest border whose band is at most [within] blocks away, or null when every band is farther. */
    fun nearestApproach(x: Double, z: Double, within: Double): BorderApproach? {
        val toEast = east - x
        val toWest = x - west
        val toSouth = south - z
        val toNorth = z - north
        val nearest = minOf(minOf(toEast, toWest), minOf(toSouth, toNorth))
        if (nearest > within) return null
        val blockX = floor(x).toInt()
        val blockZ = floor(z).toInt()
        return when (nearest) {
            toEast -> BorderApproach(blocksLeft = toEast, beyondX = bounds.maxX + 1, beyondZ = blockZ)
            toWest -> BorderApproach(blocksLeft = toWest, beyondX = bounds.minX - 1, beyondZ = blockZ)
            toSouth -> BorderApproach(blocksLeft = toSouth, beyondX = blockX, beyondZ = bounds.maxZ + 1)
            else -> BorderApproach(blocksLeft = toNorth, beyondX = blockX, beyondZ = bounds.minZ - 1)
        }
    }

    private fun step(from: Double, to: Double, low: Double, high: Double): Int =
        when {
            to >= high && to > from -> 1
            to <= low && to < from -> -1
            else -> 0
        }
}

/** [blocksLeft] blocks before the transfer band of a border, whose far side starts at block [beyondX], [beyondZ]. */
data class BorderApproach(val blocksLeft: Double, val beyondX: Int, val beyondZ: Int)
