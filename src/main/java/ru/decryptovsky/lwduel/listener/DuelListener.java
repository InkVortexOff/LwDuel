package ru.decryptovsky.lwduel.listener;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import ru.decryptovsky.lwduel.config.MessageService;
import ru.decryptovsky.lwduel.duel.DuelManager;

import java.util.Locale;

public final class DuelListener implements Listener {

    private final MessageService messages;
    private final DuelManager duels;

    public DuelListener(MessageService messages, DuelManager duels) {
        this.messages = messages;
        this.duels = duels;
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (duels.isFrozen(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && duels.isFrozen(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        duels.handleDeath(event);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        duels.handleQuit(event.getPlayer());
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        duels.handleRespawn(event);
    }

    @EventHandler
    public void onPlayerCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();

        if (!duels.isInDuel(player)) {
            return;
        }

        if (isLeaveCommand(event.getMessage())) {
            return;
        }

        event.setCancelled(true);
        messages.send(player, "commands-blocked");
    }

    private boolean isLeaveCommand(String message) {
        String normalized = message.trim();

        if (normalized.startsWith("/")) {
            normalized = normalized.substring(1).trim();
        }

        String[] parts = normalized.toLowerCase(Locale.ROOT).split("\\s+");

        if (parts.length != 2) {
            return false;
        }

        boolean duelCommand = parts[0].equals("duel") || parts[0].equals("lwduel:duel");
        return duelCommand && parts[1].equals("leave");
    }
}
