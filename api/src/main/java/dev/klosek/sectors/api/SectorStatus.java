package dev.klosek.sectors.api;

public enum SectorStatus {
    ONLINE,
    /** Refuses players until one leaves. */
    FULL,
    STARTING,
    OFFLINE
}
