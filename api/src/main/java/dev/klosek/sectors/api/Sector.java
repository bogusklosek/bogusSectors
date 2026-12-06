package dev.klosek.sectors.api;

/**
 * One server of the network, holding the blocks inside {@code bounds} of its world.
 *
 * @param mspt average milliseconds per tick
 */
public record Sector(
        String id,
        String name,
        SectorType type,
        WorldType world,
        SectorBounds bounds,
        SectorPosition spawn,
        SectorStatus status,
        int onlinePlayers,
        int maxPlayers,
        double mspt) {
}
