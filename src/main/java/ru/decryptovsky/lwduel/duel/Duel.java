package ru.decryptovsky.lwduel.duel;

import org.bukkit.Location;
import org.bukkit.scheduler.BukkitTask;
import ru.decryptovsky.lwduel.arena.Arena;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Duel {

    private final Arena arena;
    private final UUID player1;
    private final UUID player2;
    private final List<UUID> participants;
    private final Map<UUID, Location> returnLocations;
    private final Map<UUID, Integer> hits = new HashMap<>();
    private DuelPhase phase = DuelPhase.COUNTDOWN;
    private boolean teleported;
    private boolean ended;
    private boolean paused;
    private int countdownRemaining;
    private int countdownTotal;
    private long fightStartMillis;
    private long pausedDurationMillis;
    private long pauseStartedMillis;
    private BukkitTask countdownTask;

    public Duel(Arena arena, UUID player1, UUID player2, Map<UUID, Location> returnLocations) {
        this.arena = arena;
        this.player1 = player1;
        this.player2 = player2;
        this.participants = List.of(player1, player2);
        this.returnLocations = Map.copyOf(returnLocations);
    }

    public Arena getArena() {
        return arena;
    }

    public UUID getPlayer1() {
        return player1;
    }

    public UUID getPlayer2() {
        return player2;
    }

    public List<UUID> getParticipants() {
        return participants;
    }

    public UUID getOpponent(UUID player) {
        if (player1.equals(player)) {
            return player2;
        }

        if (player2.equals(player)) {
            return player1;
        }

        return null;
    }

    public boolean contains(UUID player) {
        return player1.equals(player) || player2.equals(player);
    }

    public Location getReturnLocation(UUID player) {
        Location location = returnLocations.get(player);
        return location == null ? null : location.clone();
    }

    public DuelPhase getPhase() {
        return phase;
    }

    public void setPhase(DuelPhase phase) {
        this.phase = phase;
    }

    public boolean isTeleported() {
        return teleported;
    }

    public void setTeleported(boolean teleported) {
        this.teleported = teleported;
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        if (this.paused == paused) {
            return;
        }

        this.paused = paused;

        if (phase == DuelPhase.FIGHT) {
            if (paused) {
                pauseStartedMillis = System.currentTimeMillis();
            } else if (pauseStartedMillis > 0) {
                pausedDurationMillis += System.currentTimeMillis() - pauseStartedMillis;
                pauseStartedMillis = 0;
            }
        }
    }

    public int getCountdownRemaining() {
        return countdownRemaining;
    }

    public void setCountdownRemaining(int countdownRemaining) {
        this.countdownRemaining = Math.max(0, countdownRemaining);
    }

    public int getCountdownTotal() {
        return countdownTotal;
    }

    public void setCountdownTotal(int countdownTotal) {
        this.countdownTotal = Math.max(0, countdownTotal);
    }

    public void startFight() {
        this.phase = DuelPhase.FIGHT;
        this.fightStartMillis = System.currentTimeMillis();
        this.pausedDurationMillis = 0;
        this.pauseStartedMillis = 0;
        this.paused = false;
        this.hits.clear();
    }

    public long getElapsedFightSeconds() {
        if (fightStartMillis == 0) {
            return 0;
        }

        long end = paused && pauseStartedMillis > 0 ? pauseStartedMillis : System.currentTimeMillis();
        long elapsed = end - fightStartMillis - pausedDurationMillis;
        return Math.max(0, elapsed / 1000L);
    }

    public int getHits(UUID playerId) {
        return hits.getOrDefault(playerId, 0);
    }

    public void addHit(UUID playerId) {
        hits.merge(playerId, 1, Integer::sum);
    }

    public boolean isEnded() {
        return ended;
    }

    public boolean markEnded() {
        if (ended) {
            return false;
        }

        ended = true;
        phase = DuelPhase.ENDED;
        paused = false;
        cancelTask();
        return true;
    }

    public void setCountdownTask(BukkitTask countdownTask) {
        this.countdownTask = countdownTask;
    }

    public void cancelTask() {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
    }
}
