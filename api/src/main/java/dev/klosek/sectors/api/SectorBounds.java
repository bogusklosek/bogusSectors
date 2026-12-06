package dev.klosek.sectors.api;

/** Block coordinates, all inclusive. */
public record SectorBounds(int minX, int minZ, int maxX, int maxZ) {

    public boolean contains(int blockX, int blockZ) {
        return blockX >= minX && blockX <= maxX && blockZ >= minZ && blockZ <= maxZ;
    }
}
