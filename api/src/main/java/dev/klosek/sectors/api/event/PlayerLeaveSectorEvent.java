package dev.klosek.sectors.api.event;

import dev.klosek.sectors.api.TransferCause;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/**
 * Fired on the server thread when a player is about to leave this sector, before their state is captured. Cancel it to
 * keep them here, a player in combat for example, and tell them why yourself. After a cancel the player cannot leave for
 * 2 seconds, so walking along the border fires it once per 2 seconds, not on every move.
 */
public final class PlayerLeaveSectorEvent extends PlayerEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final TransferCause cause;
    private boolean cancelled;

    public PlayerLeaveSectorEvent(Player player, TransferCause cause) {
        super(player);
        this.cause = cause;
    }

    public TransferCause getCause() {
        return cause;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
