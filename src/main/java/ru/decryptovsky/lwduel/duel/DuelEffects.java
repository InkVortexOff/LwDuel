package ru.decryptovsky.lwduel.duel;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

import java.util.UUID;

public final class DuelEffects {

    private DuelEffects() {
    }

    public static void countdown(Player player, int seconds) {
        Sound sound = seconds <= 3 ? Sound.BLOCK_NOTE_BLOCK_PLING : Sound.BLOCK_NOTE_BLOCK_HAT;
        float pitch = seconds <= 3 ? 1.3f + (3 - seconds) * 0.15f : 1.1f;
        player.playSound(player.getLocation(), sound, SoundCategory.PLAYERS, 0.8f, pitch);
    }

    public static void fightStart(Duel duel) {
        for (UUID playerId : duel.getParticipants()) {
            Player player = org.bukkit.Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 0.45f, 1.35f);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.7f, 1.4f);
            Location location = player.getLocation().add(0.0, 1.0, 0.0);
            player.getWorld().spawnParticle(Particle.CLOUD, location, 24, 0.55, 0.8, 0.55, 0.02);
            player.getWorld().spawnParticle(Particle.END_ROD, location, 14, 0.35, 0.7, 0.35, 0.04);
        }
    }

    public static void pause(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.8f, 0.7f);
    }

    public static void resume(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.PLAYERS, 0.8f, 1.6f);
    }

    public static void death(Player loser) {
        Location location = loser.getLocation().add(0.0, 1.0, 0.0);
        loser.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, location, 35, 0.5, 0.8, 0.5, 0.08);
        loser.getWorld().spawnParticle(Particle.CLOUD, location, 18, 0.5, 0.5, 0.5, 0.03);
        loser.getWorld().playSound(location, Sound.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 0.7f, 0.8f);
    }

    public static void victory(Player winner) {
        Location location = winner.getLocation().add(0.0, 1.0, 0.0);
        winner.getWorld().spawnParticle(Particle.FIREWORK, location, 45, 0.6, 0.9, 0.6, 0.12);
        winner.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, location, 24, 0.8, 0.9, 0.8, 0.02);
        winner.playSound(winner.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.9f, 1.2f);
        winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 0.7f, 1.0f);
    }

    public static void defeat(Player loser) {
        loser.playSound(loser.getLocation(), Sound.ENTITY_VILLAGER_NO, SoundCategory.PLAYERS, 0.9f, 0.9f);
    }
}
