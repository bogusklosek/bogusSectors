package dev.klosek.sectors.api;

/** How {@link Sectors#teleport} ended. */
public enum TeleportResult {
    /** The position lies in this sector and the player stands there. */
    TELEPORTED,
    /** The player is on their way to the sector holding the position and leaves this server shortly. */
    TRANSFERRED,
    /** A plugin cancelled the teleport. */
    CANCELLED,
    /** No active sector holds the position, or the one holding it went down. */
    NO_SECTOR,
    TARGET_FULL,
    /** The player crossed into this sector moments ago. */
    ON_COOLDOWN,
    /** The player is being moved already, or their last save has not reached the backend yet. */
    ALREADY_TRANSFERRING,
    /** The backend or the proxy cannot be reached; try again later. */
    UNAVAILABLE
}
