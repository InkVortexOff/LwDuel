package ru.decryptovsky.lwduel.duel;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import ru.decryptovsky.lwduel.LwDuel;
import ru.decryptovsky.lwduel.arena.Arena;
import ru.decryptovsky.lwduel.arena.ArenaManager;
import ru.decryptovsky.lwduel.config.ConfigManager;
import ru.decryptovsky.lwduel.config.MessageService;
import ru.decryptovsky.lwduel.database.DatabaseManager;
import ru.decryptovsky.lwduel.database.DuelBan;
import ru.decryptovsky.lwduel.hud.DuelHud;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

public final class DuelManager {

    private static final Title.Times COUNTDOWN_TIMES = Title.Times.times(
            Duration.ZERO,
            Duration.ofMillis(1100),
            Duration.ofMillis(200)
    );

    private static final Title.Times FIGHT_TIMES = Title.Times.times(
            Duration.ZERO,
            Duration.ofMillis(900),
            Duration.ofMillis(500)
    );

    private static final Title.Times PAUSE_TIMES = Title.Times.times(
            Duration.ZERO,
            Duration.ofSeconds(2),
            Duration.ofMillis(300)
    );

    private final LwDuel plugin;
    private final ConfigManager config;
    private final MessageService messages;
    private final ArenaManager arenas;
    private final DatabaseManager database;
    private final DuelHud hud;

    private final Map<UUID, Duel> activeDuels = new HashMap<>();
    private final Map<Arena, UUID> arenaQueues = new HashMap<>();
    private final Map<UUID, Arena> queuedArenas = new HashMap<>();
    private final Map<UUID, Map<UUID, Long>> incomingChallenges = new HashMap<>();
    private final Map<UUID, Location> pendingRespawns = new HashMap<>();

    public DuelManager(
            LwDuel plugin,
            ConfigManager config,
            MessageService messages,
            ArenaManager arenas,
            DatabaseManager database,
            DuelHud hud
    ) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.arenas = arenas;
        this.database = database;
        this.hud = hud;
    }

    public Duel getDuel(Player player) {
        return activeDuels.get(player.getUniqueId());
    }

    public boolean isInDuel(Player player) {
        return activeDuels.containsKey(player.getUniqueId());
    }

    public boolean isFrozen(Player player) {
        Duel duel = activeDuels.get(player.getUniqueId());
        return duel != null && (duel.isPaused()
                || (duel.getPhase() == DuelPhase.COUNTDOWN && duel.isTeleported()));
    }

    public boolean hasActiveDuels() {
        return !activeDuels.isEmpty();
    }

    public int getActiveDuelCount() {
        return new HashSet<>(activeDuels.values()).size();
    }

    public int getQueueCount() {
        return queuedArenas.size();
    }

    public boolean isDuelBanned(Player player) {
        return database.isDuelBanned(player.getUniqueId());
    }

    public String formatBanRemaining(UUID playerId) {
        DuelBan ban = database.getDuelBan(playerId);

        if (ban == null) {
            return "";
        }

        if (ban.permanent()) {
            return messages.raw("ban-forever");
        }

        long remainingSeconds = Math.max(0, (ban.expiresAt() - System.currentTimeMillis()) / 1000L);
        long days = remainingSeconds / 86400L;
        long hours = (remainingSeconds % 86400L) / 3600L;
        long minutes = Math.max(1L, (remainingSeconds % 3600L) / 60L);

        if (days > 0) {
            return days + " д " + hours + " ч";
        }

        if (hours > 0) {
            return hours + " ч " + minutes + " мин";
        }

        return minutes + " мин";
    }

    public Arena getQueuedArena(UUID playerId) {
        return queuedArenas.get(playerId);
    }

    public void joinQueue(Player player, Arena arena) {
        if (denyBanned(player)) {
            return;
        }

        if (activeDuels.containsKey(player.getUniqueId())) {
            messages.send(player, "already-in-duel");
            return;
        }

        if (!arena.isConfigured()) {
            messages.send(player, "arena-not-configured", "arena", arena.getDisplayName());
            return;
        }

        if (arena.isBusy()) {
            messages.send(player, "arena-busy", "arena", arena.getDisplayName());
            return;
        }

        Arena currentArena = queuedArenas.get(player.getUniqueId());

        if (currentArena == arena) {
            messages.send(player, "queue-already");
            return;
        }

        boolean switched = currentArena != null;

        if (currentArena != null) {
            removeQueuedPlayer(player.getUniqueId());
        }

        UUID waitingId = arenaQueues.get(arena);
        Player waiting = waitingId == null ? null : Bukkit.getPlayer(waitingId);

        if (waitingId != null && (waiting == null || !waiting.isOnline() || activeDuels.containsKey(waitingId))) {
            arenaQueues.remove(arena);
            queuedArenas.remove(waitingId);
            waitingId = null;
            waiting = null;
        }

        if (waiting != null) {
            if (startDuel(waiting, player, arena)) {
                return;
            }

            return;
        }

        arenaQueues.put(arena, player.getUniqueId());
        queuedArenas.put(player.getUniqueId(), arena);
        messages.send(player, switched ? "queue-switched" : "queue-joined", "arena", arena.getDisplayName());
        broadcastQueue(switched ? "queue-broadcast-switch" : "queue-broadcast-join", player, arena);
    }

    public void leaveCommand(Player player) {
        Duel duel = activeDuels.get(player.getUniqueId());

        if (duel == null) {
            Arena queuedArena = queuedArenas.get(player.getUniqueId());

            if (queuedArena == null) {
                messages.send(player, "not-in-duel");
                return;
            }

            removeQueuedPlayer(player.getUniqueId());
            messages.send(player, "queue-left", "arena", queuedArena.getDisplayName());
            broadcastQueue("queue-broadcast-leave", player, queuedArena);
            return;
        }

        Player winner = Bukkit.getPlayer(duel.getOpponent(player.getUniqueId()));
        List<ItemStack> lostItems = extractInventory(player);
        int lostExperience = Math.max(0, player.calculateTotalExperiencePoints());

        clearInventory(player);
        player.setTotalExperience(0);
        player.setLevel(0);
        player.setExp(0.0f);

        if (winner != null && winner.isOnline()) {
            finishWithWinner(duel, winner, player, lostItems, lostExperience, false, false);
        } else {
            finishWithoutWinner(duel);
        }

        messages.send(player, "duel-left");
    }

    public boolean startDuel(Player first, Player second, Arena arena) {
        if (first == null || second == null || first.getUniqueId().equals(second.getUniqueId())) {
            return false;
        }

        if (!first.isOnline() || !second.isOnline()) {
            messages.send(first.isOnline() ? first : second, "player-not-found", "player", first.isOnline() ? second.getName() : first.getName());
            return false;
        }

        if (denyBanned(first)) {
            return false;
        }

        if (denyBanned(second)) {
            return false;
        }

        if (activeDuels.containsKey(first.getUniqueId()) || activeDuels.containsKey(second.getUniqueId())) {
            messages.send(first, "already-in-duel");
            messages.send(second, "already-in-duel");
            return false;
        }

        if (!arena.isConfigured()) {
            messages.send(first, "arena-not-configured", "arena", arena.getDisplayName());
            messages.send(second, "arena-not-configured", "arena", arena.getDisplayName());
            return false;
        }

        if (arena.isBusy()) {
            messages.send(first, "arena-busy", "arena", arena.getDisplayName());
            messages.send(second, "arena-busy", "arena", arena.getDisplayName());
            return false;
        }

        Map<UUID, Location> returnLocations = new HashMap<>();
        returnLocations.put(first.getUniqueId(), first.getLocation().clone());
        returnLocations.put(second.getUniqueId(), second.getLocation().clone());

        Duel duel = new Duel(arena, first.getUniqueId(), second.getUniqueId(), returnLocations);
        activeDuels.put(first.getUniqueId(), duel);
        activeDuels.put(second.getUniqueId(), duel);

        removeQueuedPlayer(first.getUniqueId());
        removeQueuedPlayer(second.getUniqueId());
        clearChallengesFor(first.getUniqueId());
        clearChallengesFor(second.getUniqueId());
        arenas.setBusy(arena, true);

        first.closeInventory();
        second.closeInventory();

        messages.send(first, "duel-start", "opponent", second.getName(), "arena", arena.getDisplayName());
        messages.send(second, "duel-start", "opponent", first.getName(), "arena", arena.getDisplayName());

        CompletableFuture<Boolean> firstTeleport = first.teleportAsync(arenaSpawn(arena, 1));
        CompletableFuture<Boolean> secondTeleport = second.teleportAsync(arenaSpawn(arena, 2));

        CompletableFuture.allOf(firstTeleport, secondTeleport).whenComplete((ignored, throwable) -> {
            boolean success = throwable == null
                    && Boolean.TRUE.equals(firstTeleport.join())
                    && Boolean.TRUE.equals(secondTeleport.join());

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!plugin.isEnabled() || duel.isEnded()) {
                    return;
                }

                if (!success || !first.isOnline() || !second.isOnline()) {
                    if (first.isOnline()) {
                        messages.send(first, "teleport-failed");
                    }

                    if (second.isOnline()) {
                        messages.send(second, "teleport-failed");
                    }

                    finishWithoutWinner(duel);
                    return;
                }

                first.setFallDistance(0.0f);
                first.setVelocity(new Vector());
                second.setFallDistance(0.0f);
                second.setVelocity(new Vector());
                duel.setTeleported(true);
                int countdown = config.getCountdownSeconds();
                duel.setCountdownRemaining(countdown);
                duel.setCountdownTotal(countdown);
                hud.start(duel);
                beginCountdown(duel, countdown, countdown);
            });
        });

        return true;
    }

    private Location arenaSpawn(Arena arena, int number) {
        Location location = arena.getSpawn(number);

        if (location == null) {
            return null;
        }

        Location copy = location.clone();
        World world = arena.getWorld();

        if (world != null && copy.getWorld() != world) {
            copy.setWorld(world);
        }

        return copy;
    }

    public void handleDeath(PlayerDeathEvent event) {
        Player loser = event.getEntity();
        Duel duel = activeDuels.get(loser.getUniqueId());

        if (duel == null) {
            return;
        }

        List<ItemStack> lostItems = new ArrayList<>();

        for (ItemStack drop : event.getDrops()) {
            if (drop != null && drop.getType() != Material.AIR) {
                lostItems.add(drop.clone());
            }
        }

        if (lostItems.isEmpty()) {
            lostItems.addAll(extractInventory(loser));
        }

        int lostExperience = Math.max(0, loser.calculateTotalExperiencePoints());

        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setShouldDropExperience(false);
        event.setKeepLevel(false);
        event.setNewExp(0);
        event.setNewLevel(0);
        event.setNewTotalExp(0);
        event.setKeepInventory(false);

        clearInventory(loser);
        loser.setTotalExperience(0);
        loser.setLevel(0);
        loser.setExp(0.0f);

        Player winner = Bukkit.getPlayer(duel.getOpponent(loser.getUniqueId()));
        applyDeathMessage(event, loser, winner);
        DuelEffects.death(loser);

        if (winner != null && winner.isOnline()) {
            finishWithWinner(duel, winner, loser, lostItems, lostExperience, true, false);
        } else {
            finishWithoutWinner(duel);
        }
    }

    public void handleQuit(Player player) {
        UUID playerId = player.getUniqueId();

        removeQueuedPlayer(playerId);
        pendingRespawns.remove(playerId);
        clearChallengesFor(playerId);

        Duel duel = activeDuels.get(playerId);

        if (duel == null) {
            return;
        }

        Player winner = Bukkit.getPlayer(duel.getOpponent(playerId));
        List<ItemStack> lostItems = extractInventory(player);
        int lostExperience = Math.max(0, player.calculateTotalExperiencePoints());

        clearInventory(player);
        player.setTotalExperience(0);
        player.setLevel(0);
        player.setExp(0.0f);
        player.saveData();

        if (winner != null && winner.isOnline()) {
            finishWithWinner(duel, winner, player, lostItems, lostExperience, false, true);
        } else {
            finishWithoutWinner(duel);
        }
    }

    public void handleRespawn(PlayerRespawnEvent event) {
        Location location = pendingRespawns.remove(event.getPlayer().getUniqueId());

        if (location != null && location.getWorld() != null) {
            event.setRespawnLocation(location);
        }
    }

    public void sendChallenge(Player challenger, Player target) {
        if (denyBanned(challenger)) {
            return;
        }

        if (database.isDuelBanned(target.getUniqueId())) {
            messages.send(challenger, "challenge-target-banned", "player", target.getName());
            return;
        }

        if (challenger.getUniqueId().equals(target.getUniqueId())) {
            messages.send(challenger, "challenge-self");
            return;
        }

        if (activeDuels.containsKey(challenger.getUniqueId())) {
            messages.send(challenger, "already-in-duel");
            return;
        }

        if (activeDuels.containsKey(target.getUniqueId())) {
            messages.send(challenger, "challenge-target-busy", "player", target.getName());
            return;
        }

        incomingChallenges
                .computeIfAbsent(target.getUniqueId(), ignored -> new HashMap<>())
                .put(challenger.getUniqueId(), System.currentTimeMillis());

        messages.send(challenger, "challenge-sent", "player", target.getName());
        messages.send(target, "challenge-received", "player", challenger.getName());
    }

    public void acceptChallenge(Player target, String challengerName) {
        if (denyBanned(target)) {
            return;
        }

        if (activeDuels.containsKey(target.getUniqueId())) {
            messages.send(target, "already-in-duel");
            return;
        }

        UUID challengerId = findChallenge(target, challengerName);

        if (challengerId == null) {
            messages.send(target, "challenge-none");
            return;
        }

        Player challenger = Bukkit.getPlayer(challengerId);

        if (challenger == null || !challenger.isOnline()) {
            messages.send(target, "challenge-none");
            return;
        }

        if (database.isDuelBanned(challengerId)) {
            messages.send(target, "challenge-target-banned", "player", challenger.getName());
            return;
        }

        if (activeDuels.containsKey(challengerId)) {
            messages.send(target, "challenge-target-busy", "player", challenger.getName());
            return;
        }

        Arena arena = arenas.getFirstFreeConfiguredArena();

        if (arena == null) {
            messages.send(target, "no-free-arena");
            return;
        }

        if (startDuel(challenger, target, arena)) {
            messages.send(challenger, "challenge-accepted", "player", target.getName());
        }
    }

    public void denyChallenge(Player target, String challengerName) {
        UUID challengerId = findChallenge(target, challengerName);

        if (challengerId == null) {
            messages.send(target, "challenge-none");
            return;
        }

        removeChallenge(target.getUniqueId(), challengerId);
        Player challenger = Bukkit.getPlayer(challengerId);
        String challengerDisplayName = challenger != null ? challenger.getName() : "неизвестный игрок";

        messages.send(target, "challenge-denied", "player", challengerDisplayName);

        if (challenger != null && challenger.isOnline()) {
            messages.send(challenger, "challenge-denied-sender", "player", target.getName());
        }
    }

    public List<String> getChallengersFor(Player target) {
        cleanupExpiredChallenges(target.getUniqueId());
        Map<UUID, Long> challenges = incomingChallenges.get(target.getUniqueId());

        if (challenges == null) {
            return List.of();
        }

        List<String> names = new ArrayList<>();

        for (UUID challengerId : challenges.keySet()) {
            Player challenger = Bukkit.getPlayer(challengerId);

            if (challenger != null && challenger.isOnline()) {
                names.add(challenger.getName());
            }
        }

        names.sort(Comparator.comparing(String::toLowerCase));
        return names;
    }

    public void stopArena(Arena arena, CommandSender sender) {
        Duel duel = findDuelByArena(arena);

        if (duel == null) {
            if (arena.isBusy()) {
                arenas.setBusy(arena, false);
            }

            messages.send(sender, "arena-not-in-battle", "arena", arena.getDisplayName());
            return;
        }

        if (!duel.markEnded()) {
            return;
        }

        cleanupDuel(duel);

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            messages.send(player, "duel-cancelled", "arena", arena.getDisplayName());
            restorePlayer(player);
            teleport(player, resolveReturnLocation(duel, playerId));
        }

        messages.send(sender, "arena-stopped", "arena", arena.getDisplayName());
    }

    public void pauseArena(Arena arena, CommandSender sender) {
        Duel duel = findDuelByArena(arena);

        if (duel == null) {
            messages.send(sender, "arena-not-in-battle", "arena", arena.getDisplayName());
            return;
        }

        if (duel.isPaused()) {
            messages.send(sender, "arena-already-paused", "arena", arena.getDisplayName());
            return;
        }

        duel.setPaused(true);
        duel.cancelTask();
        hud.refresh(duel);

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            messages.send(player, "duel-paused");
            player.showTitle(Title.title(
                    messages.parsed("duel-paused-title"),
                    messages.parsed("duel-paused-subtitle"),
                    PAUSE_TIMES
            ));
            DuelEffects.pause(player);
        }

        messages.send(sender, "arena-paused", "arena", arena.getDisplayName());
    }

    public void resumeArena(Arena arena, CommandSender sender) {
        Duel duel = findDuelByArena(arena);

        if (duel == null) {
            messages.send(sender, "arena-not-in-battle", "arena", arena.getDisplayName());
            return;
        }

        if (!duel.isPaused()) {
            messages.send(sender, "arena-not-paused", "arena", arena.getDisplayName());
            return;
        }

        duel.setPaused(false);

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            messages.send(player, "duel-resumed");
            DuelEffects.resume(player);
        }

        if (duel.getPhase() == DuelPhase.COUNTDOWN) {
            beginCountdown(duel, duel.getCountdownRemaining(), duel.getCountdownTotal());
        } else {
            hud.refresh(duel);

            for (UUID playerId : duel.getParticipants()) {
                Player player = Bukkit.getPlayer(playerId);

                if (player != null && player.isOnline()) {
                    player.showTitle(Title.title(
                            messages.parsed("duel-resumed-title"),
                            messages.parsed("duel-resumed-subtitle"),
                            PAUSE_TIMES
                    ));
                }
            }
        }

        messages.send(sender, "arena-resumed", "arena", arena.getDisplayName());
    }

    public void kickPlayer(Player target, CommandSender sender) {
        Duel duel = activeDuels.get(target.getUniqueId());

        if (duel == null) {
            messages.send(sender, "admin-kick-not-in-duel", "player", target.getName());
            return;
        }

        Player winner = Bukkit.getPlayer(duel.getOpponent(target.getUniqueId()));
        List<ItemStack> lostItems = extractInventory(target);
        int lostExperience = Math.max(0, target.calculateTotalExperiencePoints());

        clearInventory(target);
        target.setTotalExperience(0);
        target.setLevel(0);
        target.setExp(0.0f);

        if (winner != null && winner.isOnline()) {
            finishWithWinner(duel, winner, target, lostItems, lostExperience, false, false, "admin-kick-target");
        } else {
            finishWithoutWinner(duel);
            messages.send(target, "admin-kick-target");
        }

        messages.send(sender, "admin-kick-success", "player", target.getName());
    }

    public int stopAll() {
        int stopped = 0;

        for (Duel duel : new HashSet<>(activeDuels.values())) {
            if (!duel.markEnded()) {
                continue;
            }

            cleanupDuel(duel);

            for (UUID playerId : duel.getParticipants()) {
                Player player = Bukkit.getPlayer(playerId);

                if (player == null || !player.isOnline()) {
                    continue;
                }

                messages.send(player, "duel-cancelled", "arena", duel.getArena().getDisplayName());
                restorePlayer(player);
                teleport(player, resolveReturnLocation(duel, playerId));
            }

            stopped++;
        }

        return stopped;
    }

    public void clearQueueForArena(Arena arena) {
        UUID queuedId = arenaQueues.remove(arena);

        if (queuedId == null) {
            return;
        }

        queuedArenas.remove(queuedId);
        Player player = Bukkit.getPlayer(queuedId);

        if (player != null && player.isOnline()) {
            messages.send(player, "queue-cleared");
        }
    }

    public void onConfigReload() {
        Set<UUID> queuedPlayers = new HashSet<>(queuedArenas.keySet());
        arenaQueues.clear();
        queuedArenas.clear();
        incomingChallenges.clear();

        for (UUID playerId : queuedPlayers) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                messages.send(player, "queue-cleared");
            }
        }
    }

    public void shutdown() {
        for (Duel duel : new HashSet<>(activeDuels.values())) {
            if (!duel.markEnded()) {
                continue;
            }

            cleanupDuel(duel);

            for (UUID playerId : duel.getParticipants()) {
                Player player = Bukkit.getPlayer(playerId);

                if (player == null || !player.isOnline()) {
                    continue;
                }

                restorePlayer(player);
                Location location = resolveReturnLocation(duel, playerId);

                if (location != null) {
                    player.teleport(location);
                }
            }
        }

        arenaQueues.clear();
        queuedArenas.clear();
        incomingChallenges.clear();
        pendingRespawns.clear();
    }

    private void beginCountdown(Duel duel, int seconds, int total) {
        if (duel.isEnded()) {
            return;
        }

        duel.setPhase(DuelPhase.COUNTDOWN);
        duel.setCountdownRemaining(seconds);
        duel.setCountdownTotal(Math.max(total, seconds));

        if (seconds <= 0) {
            beginFight(duel);
            return;
        }

        showCountdownTitle(duel, seconds);
        hud.refresh(duel);

        int[] remaining = {seconds};
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (duel.isEnded() || duel.isPaused()) {
                return;
            }

            remaining[0]--;
            duel.setCountdownRemaining(remaining[0]);
            hud.refresh(duel);

            if (remaining[0] > 0) {
                showCountdownTitle(duel, remaining[0]);
            } else {
                beginFight(duel);
            }
        }, 20L, 20L);

        duel.setCountdownTask(task);
    }

    private void beginFight(Duel duel) {
        if (duel.isEnded()) {
            return;
        }

        duel.cancelTask();
        duel.startFight();
        hud.refresh(duel);
        DuelEffects.fightStart(duel);

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            messages.send(player, "duel-fight-start");
            player.showTitle(Title.title(
                    messages.parsed("duel-fight-title"),
                    messages.parsed("duel-fight-subtitle"),
                    FIGHT_TIMES
            ));
        }
    }

    private void showCountdownTitle(Duel duel, int seconds) {
        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            Component title = messages.parsed("duel-countdown-title", "seconds", Integer.toString(seconds));
            Component subtitle = messages.parsed("duel-countdown-subtitle");
            player.showTitle(Title.title(title, subtitle, COUNTDOWN_TIMES));
            DuelEffects.countdown(player, seconds);
        }
    }

    private void finishWithWinner(
            Duel duel,
            Player winner,
            Player loser,
            List<ItemStack> lostItems,
            int lostExperience,
            boolean loserDied,
            boolean loserDisconnected
    ) {
        finishWithWinner(duel, winner, loser, lostItems, lostExperience, loserDied, loserDisconnected, "duel-lose");
    }

    private void finishWithWinner(
            Duel duel,
            Player winner,
            Player loser,
            List<ItemStack> lostItems,
            int lostExperience,
            boolean loserDied,
            boolean loserDisconnected,
            String loserMessageKey
    ) {
        if (!duel.markEnded()) {
            return;
        }

        cleanupDuel(duel);

        UUID winnerId = winner.getUniqueId();
        UUID loserId = loser.getUniqueId();
        String winnerName = winner.getName();
        String loserName = loser.getName();
        String arenaName = duel.getArena().getDisplayName();

        if (winner.isOnline()) {
            DuelEffects.victory(winner);
            List<ItemStack> leftovers = giveItems(winner, lostItems);

            if (lostExperience > 0) {
                winner.giveExp(lostExperience);
            }

            if (!leftovers.isEmpty()) {
                dropLeftovers(winner, leftovers);
                messages.send(winner, "inventory-overflow");
            }

            restorePlayer(winner);
            messages.send(winner, "duel-win", "loser", loserName, "arena", arenaName);
            teleport(winner, resolveReturnLocation(duel, winnerId));
        }

        database.recordDuelResult(
                        winnerId,
                        winnerName,
                        loserId,
                        loserName,
                        config.getEloKFactor(),
                        config.getEloMinimum())
                .whenComplete((result, throwable) -> {
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE,
                                "Не удалось обновить ELO игроков " + winnerName + " и " + loserName,
                                throwable);
                        return;
                    }

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!plugin.isEnabled() || result == null) {
                            return;
                        }

                        sendElo(winner, "elo-win", result.winnerOld(), result.winnerNew(), result.winnerDelta());
                        sendElo(loser, "elo-lose", result.loserOld(), result.loserNew(), result.loserDelta());
                    });
                });

        if (loserDisconnected || !loser.isOnline()) {
            return;
        }

        DuelEffects.defeat(loser);
        messages.send(loser, loserMessageKey, "winner", winnerName, "arena", arenaName);

        if (loserDied) {
            Location returnLocation = resolveReturnLocation(duel, loserId);

            if (returnLocation != null) {
                pendingRespawns.put(loserId, returnLocation);
            }

            return;
        }

        restorePlayer(loser);
        teleport(loser, resolveReturnLocation(duel, loserId));
    }

    private void finishWithoutWinner(Duel duel) {
        if (!duel.markEnded()) {
            return;
        }

        cleanupDuel(duel);

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            if (player.isDead()) {
                Location returnLocation = resolveReturnLocation(duel, playerId);

                if (returnLocation != null) {
                    pendingRespawns.put(playerId, returnLocation);
                }

                continue;
            }

            restorePlayer(player);
            teleport(player, resolveReturnLocation(duel, playerId));
        }
    }

    private void sendElo(Player player, String messageKey, int oldElo, int newElo, int delta) {
        if (player == null || !player.isOnline()) {
            return;
        }

        String signedDelta = (delta >= 0 ? "+" : "") + delta;
        messages.send(player, messageKey,
                "old", Integer.toString(oldElo),
                "new", Integer.toString(newElo),
                "delta", signedDelta);
    }

    private void applyDeathMessage(PlayerDeathEvent event, Player loser, Player winner) {
        List<String> templates = config.getStringList("death-messages");

        if (templates.isEmpty()) {
            return;
        }

        String template = templates.get(ThreadLocalRandom.current().nextInt(templates.size()));
        Component deathMessage = messages.parse(template,
                "victim", loser.getName(),
                "killer", winner == null ? "неизвестный" : winner.getName());
        event.deathMessage(deathMessage);
    }

    private void cleanupDuel(Duel duel) {
        activeDuels.remove(duel.getPlayer1(), duel);
        activeDuels.remove(duel.getPlayer2(), duel);
        duel.cancelTask();
        hud.stop(duel);
        arenas.setBusy(duel.getArena(), false);
    }

    private List<ItemStack> extractInventory(Player player) {
        List<ItemStack> items = new ArrayList<>();
        PlayerInventory inventory = player.getInventory();
        collectItems(inventory.getStorageContents(), items);
        collectItems(inventory.getArmorContents(), items);
        collectItems(inventory.getExtraContents(), items);
        return items;
    }

    private void collectItems(ItemStack[] source, List<ItemStack> destination) {
        for (ItemStack item : source) {
            if (item != null && item.getType() != Material.AIR) {
                destination.add(item.clone());
            }
        }
    }

    private void clearInventory(Player player) {
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setArmorContents(new ItemStack[4]);
        inventory.setExtraContents(new ItemStack[1]);
    }

    private List<ItemStack> giveItems(Player winner, List<ItemStack> items) {
        List<ItemStack> leftovers = new ArrayList<>();

        for (ItemStack item : items) {
            if (item == null || item.getType() == Material.AIR) {
                continue;
            }

            leftovers.addAll(winner.getInventory().addItem(item.clone()).values());
        }

        return leftovers;
    }

    private void dropLeftovers(Player winner, List<ItemStack> leftovers) {
        for (ItemStack item : leftovers) {
            winner.getWorld().dropItemNaturally(winner.getLocation(), item);
        }
    }

    private void restorePlayer(Player player) {
        player.clearActivePotionEffects();
        player.setFireTicks(0);
        player.setFallDistance(0.0f);
        player.setRemainingAir(player.getMaximumAir());
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setExhaustion(0.0f);
        player.setVelocity(new Vector());

        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        double health = maxHealth == null ? 20.0 : Math.max(1.0, maxHealth.getValue());
        player.setHealth(health);
        player.closeInventory();
    }

    private void teleport(Player player, Location location) {
        if (player == null || !player.isOnline()) {
            return;
        }

        Location destination = resolveLocation(location);

        if (destination == null) {
            return;
        }

        player.teleportAsync(destination);
    }

    private Location resolveReturnLocation(Duel duel, UUID playerId) {
        if ("exit".equals(config.getPostDuelMode())) {
            Location exit = config.getPostDuelExit();

            if (exit != null) {
                return exit;
            }
        }

        return resolveLocation(duel.getReturnLocation(playerId));
    }

    private void broadcastQueue(String key, Player player, Arena arena) {
        if (!config.isQueueBroadcastEnabled()) {
            return;
        }

        Component component = messages.message(key,
                "player", player.getName(),
                "arena", arena.getDisplayName(),
                "count", Integer.toString(arenaQueues.size()));

        plugin.getServer().broadcast(component);
    }

    private Location resolveLocation(Location location) {
        if (location != null && location.getWorld() != null) {
            return location;
        }

        if (Bukkit.getWorlds().isEmpty()) {
            return null;
        }

        return Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    private boolean denyBanned(Player player) {
        if (!database.isDuelBanned(player.getUniqueId())) {
            return false;
        }

        messages.send(player, "duel-banned", "time", formatBanRemaining(player.getUniqueId()));
        return true;
    }

    private Duel findDuelByArena(Arena arena) {
        for (Duel duel : new HashSet<>(activeDuels.values())) {
            if (duel.getArena() == arena) {
                return duel;
            }
        }

        return null;
    }

    private void removeQueuedPlayer(UUID playerId) {
        Arena arena = queuedArenas.remove(playerId);

        if (arena != null) {
            arenaQueues.remove(arena, playerId);
        }
    }

    private UUID findChallenge(Player target, String challengerName) {
        cleanupExpiredChallenges(target.getUniqueId());
        Map<UUID, Long> challenges = incomingChallenges.get(target.getUniqueId());

        if (challenges == null || challenges.isEmpty()) {
            return null;
        }

        UUID selected = null;
        long selectedTime = Long.MIN_VALUE;

        for (Map.Entry<UUID, Long> entry : challenges.entrySet()) {
            Player challenger = Bukkit.getPlayer(entry.getKey());

            if (challenger == null || !challenger.isOnline()) {
                continue;
            }

            if (challengerName != null && !challenger.getName().equalsIgnoreCase(challengerName)) {
                continue;
            }

            if (entry.getValue() > selectedTime) {
                selected = entry.getKey();
                selectedTime = entry.getValue();
            }
        }

        return selected;
    }

    private void cleanupExpiredChallenges(UUID targetId) {
        Map<UUID, Long> challenges = incomingChallenges.get(targetId);

        if (challenges == null) {
            return;
        }

        long expireMillis = config.getChallengeExpireSeconds() * 1000L;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> iterator = challenges.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, Long> entry = iterator.next();

            if (now - entry.getValue() > expireMillis || Bukkit.getPlayer(entry.getKey()) == null) {
                iterator.remove();
            }
        }

        if (challenges.isEmpty()) {
            incomingChallenges.remove(targetId);
        }
    }

    private void clearChallengesFor(UUID playerId) {
        incomingChallenges.remove(playerId);
        Iterator<Map.Entry<UUID, Map<UUID, Long>>> iterator = incomingChallenges.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, Map<UUID, Long>> entry = iterator.next();
            entry.getValue().remove(playerId);

            if (entry.getValue().isEmpty()) {
                iterator.remove();
            }
        }
    }

    private void removeChallenge(UUID targetId, UUID challengerId) {
        Map<UUID, Long> challenges = incomingChallenges.get(targetId);

        if (challenges == null) {
            return;
        }

        challenges.remove(challengerId);

        if (challenges.isEmpty()) {
            incomingChallenges.remove(targetId);
        }
    }
}
