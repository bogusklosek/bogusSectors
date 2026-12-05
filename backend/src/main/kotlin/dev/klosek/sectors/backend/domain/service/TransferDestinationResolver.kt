package dev.klosek.sectors.backend.domain.service

import dev.klosek.sectors.backend.domain.model.SectorDescriptor
import dev.klosek.sectors.backend.domain.model.TransferDestination
import dev.klosek.sectors.backend.domain.repository.SectorRepository
import dev.klosek.sectors.common.sector.SectorBounds
import dev.klosek.sectors.common.transfer.SectorLocation
import kotlin.math.hypot

// Neighbours share an edge, and a line through a corner meets both edges at once, so the crossing tolerates float error.
private const val EDGE_TOLERANCE = 1e-6

class TransferDestinationResolver(private val sectors: SectorRepository) {
    /**
     * Follows the line from [from] towards [to] border by border, always through the border ahead, until it reaches the sector holding [to].
     * The first border is crossed even when [to] is still inside [source], because players are sent from the trigger zone before it.
     * Null when the line runs into a gap between sectors, or [from] and [to] share x and z.
     */
    fun resolve(source: SectorDescriptor, from: SectorLocation, to: SectorLocation): TransferDestination? {
        val ray = Ray.between(from = from, to = to) ?: return null
        val others = sectors.findAll().filter { sector -> sector.descriptor.world == source.world && sector.descriptor.id != source.id }
        var crossedAt = ray.span(source.bounds).exit
        while (true) {
            // Sectors configured with overlapping edges may all start here; the line goes on through the one it stays in longest.
            val (next, span) = others
                .map { sector -> sector to ray.span(sector.descriptor.bounds) }
                .filter { (_, span) -> span.enter <= crossedAt + EDGE_TOLERANCE && span.exit > crossedAt + EDGE_TOLERANCE }
                .maxByOrNull { (_, span) -> span.exit }
                ?: return null
            if (ray.length < span.exit) return TransferDestination(sector = next, location = next.descriptor.arrivalPointFor(to))
            crossedAt = span.exit
        }
    }
}

/** A horizontal line from a start point; distances along it are in blocks. */
private class Ray private constructor(
    private val startX: Double,
    private val startZ: Double,
    private val stepX: Double,
    private val stepZ: Double,
    val length: Double,
) {
    /** The part of the line inside [bounds]; empty when [Span.enter] is past [Span.exit]. */
    fun span(bounds: SectorBounds): Span {
        val x = axisSpan(start = startX, step = stepX, low = bounds.minX.toDouble(), high = bounds.maxX + 1.0)
        val z = axisSpan(start = startZ, step = stepZ, low = bounds.minZ.toDouble(), high = bounds.maxZ + 1.0)
        return Span(enter = maxOf(x.enter, z.enter), exit = minOf(x.exit, z.exit))
    }

    companion object {
        fun between(from: SectorLocation, to: SectorLocation): Ray? {
            val length = hypot(to.x - from.x, to.z - from.z)
            if (length == 0.0) return null
            return Ray(
                startX = from.x,
                startZ = from.z,
                stepX = (to.x - from.x) / length,
                stepZ = (to.z - from.z) / length,
                length = length,
            )
        }
    }
}

private data class Span(val enter: Double, val exit: Double)

private fun axisSpan(start: Double, step: Double, low: Double, high: Double): Span =
    when {
        step != 0.0 -> {
            val atLow = (low - start) / step
            val atHigh = (high - start) / step
            Span(enter = minOf(atLow, atHigh), exit = maxOf(atLow, atHigh))
        }
        start in low..high -> Span(enter = Double.NEGATIVE_INFINITY, exit = Double.POSITIVE_INFINITY)
        else -> Span(enter = Double.POSITIVE_INFINITY, exit = Double.NEGATIVE_INFINITY)
    }
