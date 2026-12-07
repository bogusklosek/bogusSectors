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
        int onlinePlayers,
        int maxPlayers,
        double mspt) {

    /** Every slot is taken: the sector refuses players until one leaves. */
    public boolean full() {
        return onlinePlayers >= maxPlayers;
    }
}
