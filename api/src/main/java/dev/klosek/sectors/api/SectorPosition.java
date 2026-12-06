package dev.klosek.sectors.api;

/** A position in one world of the network, on whichever sector holds it. */
public record SectorPosition(WorldType world, double x, double y, double z, float yaw, float pitch) {
}
