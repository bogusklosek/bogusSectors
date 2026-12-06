package dev.klosek.sectors.api;

/** Why a player moves to another sector. */
public enum TransferCause {
    /** Walked, rode or was teleported over a border. */
    MOVE,
    /** Went through a nether portal. */
    NETHER_PORTAL,
    /** Went through an end portal, into or out of the End. */
    END_PORTAL,
    /** Went through an End gateway. */
    END_GATEWAY,
    /** Respawned at a bed or respawn anchor on another sector. */
    RESPAWN,
    /** Sent by a plugin through the API. */
    PLUGIN
}
