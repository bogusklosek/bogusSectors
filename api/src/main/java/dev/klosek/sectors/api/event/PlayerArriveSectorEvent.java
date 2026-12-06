package dev.klosek.sectors.api.event;

import dev.klosek.sectors.api.TransferCause;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/**
 * Fired on the server thread when a transfer brought a player to this sector, inside their
 * {@link org.bukkit.event.player.PlayerJoinEvent} at LOWEST priority: their state and player data are applied and they
 * stand where they arrived. Arrival actions run right after it. A plain join does not fire it.
 */
public final class PlayerArriveSectorEvent extends PlayerEvent {
    private static final HandlerList HANDLERS = new HandlerList();

    private final TransferCause cause;
    private final String fromSector;

    public PlayerArriveSectorEvent(Player player, TransferCause cause, String fromSector) {
        super(player);
        this.cause = cause;
        this.fromSector = fromSector;
    }

    public TransferCause getCause() {
        return cause;
    }

    /** The id of the sector the player came from. */
    public String getFromSector() {
        return fromSector;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
