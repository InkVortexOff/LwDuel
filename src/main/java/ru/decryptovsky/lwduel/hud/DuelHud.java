package ru.decryptovsky.lwduel.hud;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import ru.decryptovsky.lwduel.LwDuel;
import ru.decryptovsky.lwduel.config.MessageService;
import ru.decryptovsky.lwduel.duel.Duel;
import ru.decryptovsky.lwduel.duel.DuelPhase;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class DuelHud {

    private static final String[] ENTRY_KEYS = {
            "\u00A70\u00A7r",
            "\u00A71\u00A7r",
            "\u00A72\u00A7r",
            "\u00A73\u00A7r"
    };

    private final LwDuel plugin;
    private final MessageService messages;
    private final Map<Duel, Session> sessions = new HashMap<>();

    public DuelHud(LwDuel plugin, MessageService messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    public void start(Duel duel) {
        if (sessions.containsKey(duel)) {
            return;
        }

        Session session = new Session();
        ScoreboardManager manager = Bukkit.getScoreboardManager();

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            session.previousScoreboards.put(playerId, player.getScoreboard());
            session.boards.put(playerId, createBoard(player, duel, manager));
            player.setScoreboard(session.boards.get(playerId).scoreboard);
        }

        BossBar bossBar = BossBar.bossBar(
                messages.parsed("bossbar-countdown", "seconds", Integer.toString(duel.getCountdownRemaining())),
                1.0f,
                BossBar.Color.YELLOW,
                BossBar.Overlay.PROGRESS
        );
        session.bossBar = bossBar;

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                player.showBossBar(bossBar);
            }
        }

        session.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> update(duel), 0L, 10L);
        sessions.put(duel, session);
        update(duel);
    }

    public void refresh(Duel duel) {
        if (sessions.containsKey(duel)) {
            update(duel);
        }
    }

    public void stop(Duel duel) {
        Session session = sessions.remove(duel);

        if (session == null) {
            return;
        }

        if (session.task != null) {
            session.task.cancel();
        }

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                continue;
            }

            if (session.bossBar != null) {
                player.hideBossBar(session.bossBar);
            }

            Scoreboard previous = session.previousScoreboards.get(playerId);
            player.setScoreboard(previous == null
                    ? Bukkit.getScoreboardManager().getMainScoreboard()
                    : previous);
        }
    }

    private void update(Duel duel) {
        Session session = sessions.get(duel);

        if (session == null) {
            return;
        }

        if (duel.isEnded()) {
            stop(duel);
            return;
        }

        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);
            PlayerBoard board = session.boards.get(playerId);

            if (player == null || !player.isOnline() || board == null) {
                continue;
            }

            UUID opponentId = duel.getOpponent(playerId);
            Player opponent = opponentId == null ? null : Bukkit.getPlayer(opponentId);

            board.timer.prefix(timerLine(duel));
            board.ownHealth.prefix(messages.parsed("scoreboard-health-self",
                    "health", formatHealth(player.getHealth())));
            board.opponentHealth.prefix(messages.parsed("scoreboard-health-opponent",
                    "player", opponent == null ? "—" : opponent.getName(),
                    "health", opponent == null ? "—" : formatHealth(opponent.getHealth())));
            board.score.prefix(messages.parsed("scoreboard-score",
                    "first", Integer.toString(duel.getHits(duel.getPlayer1())),
                    "second", Integer.toString(duel.getHits(duel.getPlayer2()))));
        }

        updateBossBar(duel, session);
    }

    private PlayerBoard createBoard(Player player, Duel duel, ScoreboardManager manager) {
        Scoreboard board = manager.getNewScoreboard();
        Objective objective = board.registerNewObjective(
                "lwduel",
                Criteria.DUMMY,
                messages.parsed("scoreboard-title", "arena", duel.getArena().getDisplayName())
        );
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);

        Team timer = createLine(board, objective, 0, 4);
        Team ownHealth = createLine(board, objective, 1, 3);
        Team opponentHealth = createLine(board, objective, 2, 2);
        Team score = createLine(board, objective, 3, 1);

        return new PlayerBoard(board, timer, ownHealth, opponentHealth, score);
    }

    private Team createLine(Scoreboard board, Objective objective, int index, int score) {
        Team team = board.registerNewTeam("lwd_" + index);
        String entry = ENTRY_KEYS[index];
        team.addEntry(entry);
        team.prefix(Component.empty());
        objective.getScore(entry).setScore(score);
        return team;
    }

    private Component timerLine(Duel duel) {
        if (duel.isPaused()) {
            return messages.parsed("scoreboard-paused");
        }

        if (duel.getPhase() == DuelPhase.COUNTDOWN) {
            return messages.parsed("scoreboard-countdown",
                    "seconds", Integer.toString(duel.getCountdownRemaining()));
        }

        return messages.parsed("scoreboard-time", "time", formatTime(duel.getElapsedFightSeconds()));
    }

    private void updateBossBar(Duel duel, Session session) {
        BossBar bossBar = session.bossBar;

        if (bossBar == null) {
            return;
        }

        if (duel.isPaused()) {
            bossBar.name(messages.parsed("bossbar-paused"));
            bossBar.progress(1.0f);
            bossBar.color(BossBar.Color.RED);
            showBossBar(duel, bossBar);
            return;
        }

        if (duel.getPhase() == DuelPhase.COUNTDOWN) {
            int total = Math.max(1, duel.getCountdownTotal());
            int remaining = Math.max(0, duel.getCountdownRemaining());
            bossBar.name(messages.parsed("bossbar-countdown",
                    "seconds", Integer.toString(remaining)));
            bossBar.progress(Math.min(1.0f, Math.max(0.0f, (float) remaining / total)));
            bossBar.color(BossBar.Color.YELLOW);
            showBossBar(duel, bossBar);
            return;
        }

        hideBossBar(duel, bossBar);
    }

    private void showBossBar(Duel duel, BossBar bossBar) {
        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                player.showBossBar(bossBar);
            }
        }
    }

    private void hideBossBar(Duel duel, BossBar bossBar) {
        for (UUID playerId : duel.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                player.hideBossBar(bossBar);
            }
        }
    }

    private String formatHealth(double health) {
        return String.format(Locale.ROOT, "%.1f", Math.max(0.0, health));
    }

    private String formatTime(long seconds) {
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainingSeconds = seconds % 60;

        if (hours > 0) {
            return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, remainingSeconds);
        }

        return String.format(Locale.ROOT, "%02d:%02d", minutes, remainingSeconds);
    }

    private static final class Session {
        private final Map<UUID, Scoreboard> previousScoreboards = new HashMap<>();
        private final Map<UUID, PlayerBoard> boards = new HashMap<>();
        private BossBar bossBar;
        private BukkitTask task;
    }

    private record PlayerBoard(
            Scoreboard scoreboard,
            Team timer,
            Team ownHealth,
            Team opponentHealth,
            Team score
    ) {
    }
}
