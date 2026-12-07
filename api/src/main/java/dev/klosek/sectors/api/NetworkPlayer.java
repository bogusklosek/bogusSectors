package dev.klosek.sectors.api;

import java.util.UUID;

/** A player online on the sector {@code sectorId}, as {@link Sectors#findPlayer} found them. */
public record NetworkPlayer(UUID id, String name, String sectorId) {
}
