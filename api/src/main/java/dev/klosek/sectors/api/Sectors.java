package dev.klosek.sectors.api;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * The sector network as seen from this sector. Declare {@code depend: [Sectors]} in your plugin.yml, then call
 * {@link #get()} in or after {@code onEnable}.
 */
public interface Sectors {

    /** @throws IllegalStateException when the Sectors plugin is not enabled */
    static Sectors get() {
        Sectors sectors = Bukkit.getServicesManager().load(Sectors.class);
        if (sectors == null) {
            throw new IllegalStateException("the Sectors plugin is not enabled");
        }
        return sectors;
    }

    /** This sector, with its player count and tick time of this moment. */
    Sector currentSector();

    /** Every active sector of every world, this one included, as the backend listed them up to 5 seconds ago. */
    List<Sector> sectors();

    /** The active sector with {@code id}, as listed by {@link #sectors()}, or null. */
    @Nullable Sector sector(String id);

    /** The active sector of {@code world} holding the block at {@code x}, {@code z}, or null when no sector holds it. */
    @Nullable Sector sectorAt(WorldType world, double x, double z);

    /**
     * True from the moment {@code player} starts leaving for another sector until they leave this server, or until the
     * transfer is refused and they stay.
     *
     * @throws IllegalStateException when called off the server thread
     */
    boolean isTransferring(Player player);

    /**
     * The player {@code id} on whichever sector they are, or null when they are on none. The proxy answers it, so call it
     * from any thread and expect a round trip; the future completes on the server thread.
     *
     * <p>The future fails when the backend or the proxy cannot be reached.
     */
    CompletableFuture<@Nullable NetworkPlayer> findPlayer(UUID id);

    /** {@link #findPlayer(UUID)} by name, ignoring case. */
    CompletableFuture<@Nullable NetworkPlayer> findPlayer(String name);

    /**
     * Moves {@code player} to {@code position}: a plain teleport when it lies in this sector, a transfer to the sector
     * holding it otherwise. A transfer lands on the nearest point outside the target's border trigger zone, and the
     * transfer cooldown applies to it as to walking across a border. Call it on the server thread; the future completes
     * there.
     *
     * <p>The future fails only when the backend took the transfer but its outcome is unknown; the player is then kicked,
     * because the proxy may still move them.
     *
     * @throws IllegalStateException when called off the server thread
     */
    CompletableFuture<TeleportResult> teleport(Player player, SectorPosition position);

    /**
     * {@link #teleport(Player, SectorPosition)}, then runs {@code action} with {@code payload} where the player ends up:
     * right after a teleport within this sector, or on the target sector at the end of their join, after
     * {@link dev.klosek.sectors.api.event.PlayerArriveSectorEvent}. The action runs at most once: not at all when the
     * teleport fails or the player never reaches the target.
     *
     * @throws IllegalArgumentException when the encoded payload is larger than 64 KiB
     * @throws IllegalStateException when called off the server thread
     */
    <T> CompletableFuture<TeleportResult> teleport(Player player, SectorPosition position, ArrivalAction<T> action, T payload);

    /**
     * Registers data that travels with every player across sectors and is saved with their state. Register each key once,
     * in {@code onEnable}.
     *
     * @throws IllegalStateException when {@code key} is registered already
     */
    <T> PlayerDataKey<T> registerPlayerData(SectorsKey key, DataCodec<T> codec);

    /**
     * Registers what runs when a player arrives through {@code action}. The sector the player arrives at runs its own
     * handler, so register the action in {@code onEnable} on every sector. The handler runs on the server thread; an
     * exception it throws is logged.
     *
     * @throws IllegalStateException when {@code key} is registered already
     */
    <T> ArrivalAction<T> registerArrivalAction(SectorsKey key, DataCodec<T> codec, BiConsumer<Player, T> handler);

    /**
     * Opens the channel {@code key}, which connects your plugin on every sector. {@code handler} gets the id of the
     * sending sector and the message, on the server thread; an exception it throws is logged. A sector that did not open
     * the channel drops its messages.
     *
     * @throws IllegalStateException when {@code key} is registered already
     */
    <T> SectorChannel<T> registerChannel(SectorsKey key, DataCodec<T> codec, BiConsumer<String, T> handler);
}
