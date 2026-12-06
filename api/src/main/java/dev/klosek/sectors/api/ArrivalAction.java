package dev.klosek.sectors.api;

/**
 * Something to do with a player on the sector a teleport takes them to, such as a welcome message or opening a menu.
 * Register it with {@link Sectors#registerArrivalAction} and pass it to
 * {@link Sectors#teleport(org.bukkit.entity.Player, SectorPosition, ArrivalAction, Object)}.
 */
public interface ArrivalAction<T> {

    SectorsKey key();
}
