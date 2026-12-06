package dev.klosek.sectors.api;

import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * One plugin's data about a player, carried to every sector they enter. It can be read and written from any thread,
 * from {@code PlayerJoinEvent} until {@code PlayerQuitEvent} of the player.
 *
 * <p>Values must be immutable: {@link #get} returns the instance it holds, and only {@link #set} records a change. A
 * change made while the player is being transferred, after their state left this sector, is lost.
 */
public interface PlayerDataKey<T> {

    SectorsKey key();

    @Nullable T get(Player player);

    /**
     * Null removes the value.
     *
     * @throws IllegalStateException when the player is not on this sector
     * @throws IllegalArgumentException when the encoded value is larger than 64 KiB
     */
    void set(Player player, @Nullable T value);
}
