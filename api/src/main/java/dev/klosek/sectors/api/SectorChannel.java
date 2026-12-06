package dev.klosek.sectors.api;

/**
 * Sends messages to the same channel on the other sectors, relayed by the backend. Delivery is best effort: a sector that
 * is down, or too busy to keep up, misses a message, and nothing is retried. Get one from {@link Sectors#registerChannel}.
 */
public interface SectorChannel<T> {

    SectorsKey key();

    /**
     * Sends {@code message} to every other sector. Any thread.
     *
     * @return false when it was not sent: the backend cannot be reached, or the connection to it is backed up
     * @throws IllegalArgumentException when the encoded message is larger than 64 KiB
     */
    boolean sendToAll(T message);

    /** Sends {@code message} to the sector {@code sectorId} only, as {@link #sendToAll} does to every sector. */
    boolean sendTo(String sectorId, T message);
}
