package ru.decryptovsky.lwduel.command;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import ru.decryptovsky.lwduel.LwDuel;
import ru.decryptovsky.lwduel.arena.Arena;
import ru.decryptovsky.lwduel.arena.ArenaManager;
import ru.decryptovsky.lwduel.config.ConfigManager;
import ru.decryptovsky.lwduel.config.MessageService;
import ru.decryptovsky.lwduel.database.DatabaseManager;
import ru.decryptovsky.lwduel.database.PlayerStats;
import ru.decryptovsky.lwduel.duel.DuelManager;
import ru.decryptovsky.lwduel.gui.ArenaMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Level;

public final class DuelCommand implements TabExecutor {

    private static final String ADMIN_PERMISSION = "lwduel.admin";

    private final LwDuel plugin;
    private final ConfigManager config;
    private final MessageService messages;
    private final ArenaManager arenas;
    private final DuelManager duels;
    private final DatabaseManager database;
    private final ArenaMenu menu;

    public DuelCommand(
            LwDuel plugin,
            ConfigManager config,
            MessageService messages,
            ArenaManager arenas,
            DuelManager duels,
            DatabaseManager database,
            ArenaMenu menu
    ) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.arenas = arenas;
        this.duels = duels;
        this.database = database;
        this.menu = menu;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            messages.send(sender, "root-usage");
            return true;
        }

        String subCommand = args[0].toLowerCase(Locale.ROOT);

        switch (subCommand) {
            case "gui" -> handleGui(sender, args);
            case "challenge" -> handleChallenge(sender, args);
            case "accept" -> handleAccept(sender, args);
            case "deny" -> handleDeny(sender, args);
            case "leave" -> handleLeave(sender, args);
            case "stats" -> handleStats(sender, args);
            case "admin" -> handleAdmin(sender, args);
            default -> {
                if (args.length == 1 && Bukkit.getPlayerExact(args[0]) != null) {
                    handleDirectChallenge(sender, args[0]);
                } else {
                    messages.send(sender, "unknown-subcommand");
                }
            }
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            if (sender.hasPermission("lwduel.player.gui")) {
                completions.add("gui");
            }

            if (sender.hasPermission("lwduel.player.challenge")) {
                completions.add("challenge");
            }

            if (sender.hasPermission("lwduel.player.accept")) {
                completions.add("accept");
            }

            if (sender.hasPermission("lwduel.player.deny")) {
                completions.add("deny");
            }

            if (sender.hasPermission("lwduel.player.leave")) {
                completions.add("leave");
            }

            if (sender.hasPermission("lwduel.player.stats")) {
                completions.add("stats");
            }

            if (sender.hasPermission(ADMIN_PERMISSION)) {
                completions.add("admin");
            }

            if (sender.hasPermission("lwduel.player.challenge")) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (!(sender instanceof Player source)
                            || !source.getUniqueId().equals(player.getUniqueId())) {
                        completions.add(player.getName());
                    }
                }
            }

            return filter(completions, args[0]);
        }

        String subCommand = args[0].toLowerCase(Locale.ROOT);

        if (args.length == 2) {
            switch (subCommand) {
                case "challenge" -> {
                    if (sender.hasPermission("lwduel.player.challenge")) {
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            if (!(sender instanceof Player source) || !source.getUniqueId().equals(player.getUniqueId())) {
                                completions.add(player.getName());
                            }
                        }
                    }
                }
                case "accept" -> {
                    if (sender instanceof Player player && sender.hasPermission("lwduel.player.accept")) {
                        completions.addAll(duels.getChallengersFor(player));
                    }
                }
                case "deny" -> {
                    if (sender instanceof Player player && sender.hasPermission("lwduel.player.deny")) {
                        completions.addAll(duels.getChallengersFor(player));
                    }
                }
                case "stats" -> {
                    if (sender.hasPermission("lwduel.player.stats")) {
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            completions.add(player.getName());
                        }
                    }
                }
                case "admin" -> {
                    if (sender.hasPermission(ADMIN_PERMISSION)) {
                        completions.add("createarena");
                        completions.add("setworld");
                        completions.add("tp");
                        completions.add("setexit");
                        completions.add("exit");
                        completions.add("setspawn");
                        completions.add("deletearena");
                        completions.add("list");
                        completions.add("stop");
                        completions.add("stopall");
                        completions.add("pause");
                        completions.add("resume");
                        completions.add("kick");
                        completions.add("ban");
                        completions.add("unban");
                        completions.add("health");
                        completions.add("reload");
                    }
                }
                default -> {
                }
            }

            return filter(completions, args[1]);
        }

        if (!subCommand.equals("admin") || !sender.hasPermission(ADMIN_PERMISSION)) {
            return List.of();
        }

        String adminSubCommand = args[1].toLowerCase(Locale.ROOT);

        if (args.length == 3 && adminSubCommand.equals("setexit")) {
            completions.add("clear");
            return filter(completions, args[2]);
        }

        if (args.length == 3) {
            if (adminSubCommand.equals("setspawn")
                    || adminSubCommand.equals("setworld")
                    || adminSubCommand.equals("tp")
                    || adminSubCommand.equals("deletearena")
                    || adminSubCommand.equals("stop")
                    || adminSubCommand.equals("pause")
                    || adminSubCommand.equals("resume")) {
                for (Arena arena : arenas.getArenas()) {
                    completions.add(arena.getConfigKey());
                }
            } else if (adminSubCommand.equals("kick")
                    || adminSubCommand.equals("ban")
                    || adminSubCommand.equals("unban")) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    completions.add(player.getName());
                }
            }

            return filter(completions, args[2]);
        }

        if (args.length == 4 && (adminSubCommand.equals("setspawn") || adminSubCommand.equals("tp"))) {
            completions.add("1");
            completions.add("2");
            return filter(completions, args[3]);
        }

        if (args.length == 4 && adminSubCommand.equals("setworld")) {
            for (World world : Bukkit.getWorlds()) {
                completions.add(world.getName());
            }
            return filter(completions, args[3]);
        }

        if (args.length == 4 && adminSubCommand.equals("createarena")) {
            for (World world : Bukkit.getWorlds()) {
                completions.add(world.getName());
            }
            return filter(completions, args[3]);
        }

        if (args.length == 4 && adminSubCommand.equals("ban")) {
            completions.add("forever");
            completions.add(Integer.toString(config.getDefaultBanMinutes()));
            return filter(completions, args[3]);
        }

        return List.of();
    }

    private void handleGui(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (!player.hasPermission("lwduel.player.gui")) {
            messages.send(player, "no-permission");
            return;
        }

        if (args.length != 1) {
            messages.send(player, "usage", "usage", "/duel gui");
            return;
        }

        menu.open(player);
    }

    private void handleChallenge(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (!player.hasPermission("lwduel.player.challenge")) {
            messages.send(player, "no-permission");
            return;
        }

        if (args.length != 2) {
            messages.send(player, "challenge-usage");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[1]);

        if (target == null) {
            messages.send(player, "player-not-found", "player", args[1]);
            return;
        }

        duels.sendChallenge(player, target);
    }

    private void handleDirectChallenge(CommandSender sender, String name) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (!player.hasPermission("lwduel.player.challenge")) {
            messages.send(player, "no-permission");
            return;
        }

        Player target = Bukkit.getPlayerExact(name);

        if (target == null) {
            messages.send(player, "player-not-found", "player", name);
            return;
        }

        duels.sendChallenge(player, target);
    }

    private void handleAccept(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (!player.hasPermission("lwduel.player.accept")) {
            messages.send(player, "no-permission");
            return;
        }

        if (args.length > 2) {
            messages.send(player, "accept-usage");
            return;
        }

        duels.acceptChallenge(player, args.length == 2 ? args[1] : null);
    }

    private void handleDeny(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (!player.hasPermission("lwduel.player.deny")) {
            messages.send(player, "no-permission");
            return;
        }

        if (args.length > 2) {
            messages.send(player, "deny-usage");
            return;
        }

        duels.denyChallenge(player, args.length == 2 ? args[1] : null);
    }

    private void handleLeave(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (!player.hasPermission("lwduel.player.leave")) {
            messages.send(player, "no-permission");
            return;
        }

        if (args.length != 1) {
            messages.send(player, "usage", "usage", "/duel leave");
            return;
        }

        duels.leaveCommand(player);
    }

    private void handleStats(CommandSender sender, String[] args) {
        if (!sender.hasPermission("lwduel.player.stats")) {
            messages.send(sender, "no-permission");
            return;
        }

        if (args.length > 2) {
            messages.send(sender, "stats-usage");
            return;
        }

        if (args.length == 1 && !(sender instanceof Player)) {
            messages.send(sender, "stats-usage");
            return;
        }

        String requestedName = args.length == 2
                ? args[1]
                : ((Player) sender).getName();

        Player onlineTarget = Bukkit.getPlayerExact(requestedName);
        String displayName = onlineTarget != null ? onlineTarget.getName() : requestedName;

        if (onlineTarget != null) {
            database.getStats(onlineTarget.getUniqueId(), displayName)
                    .whenComplete((stats, throwable) -> showStats(sender, displayName, stats, throwable));
        } else {
            database.getStatsByName(requestedName)
                    .whenComplete((stats, throwable) -> showStats(sender, displayName, stats, throwable));
        }
    }

    private void showStats(CommandSender sender, String displayName, PlayerStats stats, Throwable throwable) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!plugin.isEnabled()) {
                return;
            }

            if (throwable != null || stats == null) {
                plugin.getLogger().log(Level.SEVERE, "Не удалось получить статистику игрока " + displayName, throwable);
                messages.send(sender, "stats-error");
                return;
            }

            messages.send(sender, "stats-header", "player", stats.name());
            messages.send(sender, "stats-format",
                    "wins", Integer.toString(stats.wins()),
                    "losses", Integer.toString(stats.losses()));
            messages.send(sender, "stats-elo", "elo", Integer.toString(stats.elo()));
        });
    }

    private void handleAdmin(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            messages.send(sender, "no-permission");
            return;
        }

        if (args.length < 2) {
            messages.send(sender, "admin-usage");
            return;
        }

        String adminCommand = args[1].toLowerCase(Locale.ROOT);

        switch (adminCommand) {
            case "createarena" -> handleCreateArena(sender, args);
            case "setworld" -> handleSetWorld(sender, args);
            case "tp" -> handleTeleportToArena(sender, args);
            case "setexit" -> handleSetExit(sender, args);
            case "exit" -> handleExitTeleport(sender, args);
            case "setspawn" -> handleSetSpawn(sender, args);
            case "deletearena" -> handleDeleteArena(sender, args);
            case "list" -> handleList(sender, args);
            case "stop" -> handleStop(sender, args);
            case "stopall" -> handleStopAll(sender, args);
            case "pause" -> handlePause(sender, args);
            case "resume" -> handleResume(sender, args);
            case "kick" -> handleKick(sender, args);
            case "ban" -> handleBan(sender, args);
            case "unban" -> handleUnban(sender, args);
            case "health" -> handleHealth(sender, args);
            case "reload" -> handleReload(sender, args);
            default -> messages.send(sender, "admin-usage");
        }
    }

    private void handleCreateArena(CommandSender sender, String[] args) {
        if (args.length != 3 && args.length != 4) {
            messages.send(sender, "usage", "usage", "/duel admin createarena [название] [мир]");
            return;
        }

        String name = args[2];

        if (!ConfigManager.isValidArenaName(name)) {
            messages.send(sender, "arena-invalid-name");
            return;
        }

        if (arenas.exists(name)) {
            messages.send(sender, "arena-exists", "arena", name);
            return;
        }

        String worldName;

        if (args.length == 4) {
            worldName = args[3];

            if (Bukkit.getWorld(worldName) == null) {
                messages.send(sender, "arena-world-invalid", "world", worldName);
                return;
            }
        } else if (sender instanceof Player player) {
            worldName = player.getWorld().getName();
        } else {
            worldName = null;
        }

        Arena arena = arenas.createArena(name, worldName);

        if (arena == null) {
            messages.send(sender, "config-error");
            return;
        }

        messages.send(sender, "arena-created",
                "arena", arena.getDisplayName(),
                "world", arena.getWorldName() == null ? "—" : arena.getWorldName());
    }

    private void handleSetWorld(CommandSender sender, String[] args) {
        if (args.length != 4) {
            messages.send(sender, "usage", "usage", "/duel admin setworld [арена] [мир]");
            return;
        }

        Arena arena = arenas.getArena(args[2]);

        if (arena == null) {
            messages.send(sender, "arena-not-found", "arena", args[2]);
            return;
        }

        if (arena.isBusy()) {
            messages.send(sender, "arena-busy", "arena", arena.getDisplayName());
            return;
        }

        String worldName = args[3];

        if (Bukkit.getWorld(worldName) == null) {
            messages.send(sender, "arena-world-invalid", "world", worldName);
            return;
        }

        if (!arenas.setWorld(arena, worldName)) {
            messages.send(sender, "config-error");
            return;
        }

        messages.send(sender, "arena-world-set",
                "arena", arena.getDisplayName(),
                "world", worldName);

        Location first = arena.getSpawn1();
        Location second = arena.getSpawn2();
        boolean spawnElsewhere = (first != null && first.getWorld() != null
                    && !worldName.equals(first.getWorld().getName()))
                || (second != null && second.getWorld() != null
                    && !worldName.equals(second.getWorld().getName()));

        if (spawnElsewhere) {
            messages.send(sender, "arena-world-spawn-warning",
                    "arena", arena.getDisplayName(),
                    "world", worldName);
        }
    }

    private void handleTeleportToArena(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (args.length != 3 && args.length != 4) {
            messages.send(sender, "usage", "usage", "/duel admin tp [арена] [1|2]");
            return;
        }

        Arena arena = arenas.getArena(args[2]);

        if (arena == null) {
            messages.send(sender, "arena-not-found", "arena", args[2]);
            return;
        }

        Location target = null;

        if (args.length == 4) {
            int number;

            try {
                number = Integer.parseInt(args[3]);
            } catch (NumberFormatException exception) {
                messages.send(sender, "arena-invalid-spawn");
                return;
            }

            if (number != 1 && number != 2) {
                messages.send(sender, "arena-invalid-spawn");
                return;
            }

            target = arena.getSpawn(number);
        } else {
            target = arena.getSpawn1() != null ? arena.getSpawn1() : arena.getSpawn2();
        }

        if (target == null) {
            World world = arena.getWorld();

            if (world == null) {
                messages.send(sender, "arena-world-invalid",
                        "world", arena.getWorldName() == null ? "—" : arena.getWorldName());
                return;
            }

            messages.send(sender, "arena-tp-no-spawn",
                    "arena", arena.getDisplayName(),
                    "world", world.getName());
            player.teleport(world.getSpawnLocation());
            return;
        }

        messages.send(sender, "arena-tp-self",
                "arena", arena.getDisplayName(),
                "world", target.getWorld() == null ? "—" : target.getWorld().getName());
        player.teleport(target);
    }

    private void handleSetSpawn(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (args.length != 4) {
            messages.send(sender, "usage", "usage", "/duel admin setspawn [арена] [1|2]");
            return;
        }

        Arena arena = arenas.getArena(args[2]);

        if (arena == null) {
            messages.send(sender, "arena-not-found", "arena", args[2]);
            return;
        }

        int number;

        try {
            number = Integer.parseInt(args[3]);
        } catch (NumberFormatException exception) {
            messages.send(sender, "arena-invalid-spawn");
            return;
        }

        if (number != 1 && number != 2) {
            messages.send(sender, "arena-invalid-spawn");
            return;
        }

        if (arena.getWorldName() != null
                && !arena.getWorldName().equals(player.getWorld().getName())) {
            messages.send(player, "arena-world-mismatch",
                    "arena", arena.getDisplayName(),
                    "world", arena.getWorldName());
            return;
        }

        if (arena.getWorldName() == null) {
            arena.setWorldName(player.getWorld().getName());
        }

        if (!arenas.setSpawn(arena, number, player.getLocation())) {
            messages.send(sender, "config-error");
            return;
        }

        messages.send(sender, "arena-spawn-set",
                "arena", arena.getDisplayName(),
                "spawn", Integer.toString(number));
    }

    private void handleSetExit(CommandSender sender, String[] args) {
        if (args.length == 3 && args[2].equalsIgnoreCase("clear")) {
            if (!config.clearPostDuelExit()) {
                messages.send(sender, "config-error");
                return;
            }

            messages.send(sender, "exit-cleared");
            return;
        }

        if (args.length != 2) {
            messages.send(sender, "usage", "usage", "/duel admin setexit [clear]");
            return;
        }

        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        Location location = player.getLocation();

        if (!config.setPostDuelExit(location)) {
            messages.send(sender, "config-error");
            return;
        }

        messages.send(sender, "exit-set",
                "world", location.getWorld() == null ? "—" : location.getWorld().getName(),
                "x", "%.1f".formatted(location.getX()),
                "y", "%.1f".formatted(location.getY()),
                "z", "%.1f".formatted(location.getZ()));
    }

    private void handleExitTeleport(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }

        if (args.length != 2) {
            messages.send(sender, "usage", "usage", "/duel admin exit");
            return;
        }

        Location exit = config.getPostDuelExit();

        if (exit == null) {
            messages.send(sender, "exit-not-set");
            return;
        }

        player.teleport(exit);
        messages.send(sender, "exit-teleport",
                "world", exit.getWorld() == null ? "—" : exit.getWorld().getName());
    }

    private void handleDeleteArena(CommandSender sender, String[] args) {
        if (args.length != 3) {
            messages.send(sender, "usage", "usage", "/duel admin deletearena [название]");
            return;
        }

        Arena arena = arenas.getArena(args[2]);

        if (arena == null) {
            messages.send(sender, "arena-not-found", "arena", args[2]);
            return;
        }

        if (arena.isBusy()) {
            messages.send(sender, "arena-busy", "arena", arena.getDisplayName());
            return;
        }

        if (!arenas.deleteArena(arena)) {
            messages.send(sender, "config-error");
            return;
        }

        duels.clearQueueForArena(arena);
        messages.send(sender, "arena-deleted", "arena", arena.getDisplayName());
    }

    private void handleList(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "usage", "usage", "/duel admin list");
            return;
        }

        List<Arena> arenaList = arenas.getArenas();

        if (arenaList.isEmpty()) {
            messages.send(sender, "admin-list-empty");
            return;
        }

        messages.send(sender, "admin-list-header");

        for (Arena arena : arenaList) {
            String configured = messages.raw(arena.isConfigured()
                    ? "admin-status-configured"
                    : "admin-status-not-configured");
            String state = messages.raw(arena.isBusy()
                    ? "admin-status-busy"
                    : "admin-status-free");

            messages.send(sender, "admin-list-entry",
                    "arena", arena.getDisplayName(),
                    "world", arena.getWorldName() == null ? "—" : arena.getWorldName(),
                    "configured", configured,
                    "state", state);
        }
    }

    private void handleStop(CommandSender sender, String[] args) {
        if (args.length != 3) {
            messages.send(sender, "usage", "usage", "/duel admin stop [название]");
            return;
        }

        Arena arena = arenas.getArena(args[2]);

        if (arena == null) {
            messages.send(sender, "arena-not-found", "arena", args[2]);
            return;
        }

        duels.stopArena(arena, sender);
    }

    private void handleStopAll(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "usage", "usage", "/duel admin stopall");
            return;
        }

        int stopped = duels.stopAll();
        messages.send(sender, "admin-stopall-success", "count", Integer.toString(stopped));
    }

    private void handlePause(CommandSender sender, String[] args) {
        if (args.length != 3) {
            messages.send(sender, "usage", "usage", "/duel admin pause [арена]");
            return;
        }

        Arena arena = arenas.getArena(args[2]);

        if (arena == null) {
            messages.send(sender, "arena-not-found", "arena", args[2]);
            return;
        }

        duels.pauseArena(arena, sender);
    }

    private void handleResume(CommandSender sender, String[] args) {
        if (args.length != 3) {
            messages.send(sender, "usage", "usage", "/duel admin resume [арена]");
            return;
        }

        Arena arena = arenas.getArena(args[2]);

        if (arena == null) {
            messages.send(sender, "arena-not-found", "arena", args[2]);
            return;
        }

        duels.resumeArena(arena, sender);
    }

    private void handleKick(CommandSender sender, String[] args) {
        if (args.length != 3) {
            messages.send(sender, "usage", "usage", "/duel admin kick [ник]");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[2]);

        if (target == null) {
            messages.send(sender, "player-not-found", "player", args[2]);
            return;
        }

        duels.kickPlayer(target, sender);
    }

    private void handleBan(CommandSender sender, String[] args) {
        if (args.length < 3 || args.length > 4) {
            messages.send(sender, "usage", "usage", "/duel admin ban [ник] [минуты|forever]");
            return;
        }

        Player onlineTarget = Bukkit.getPlayerExact(args[2]);
        UUID targetId;
        String targetName;

        if (onlineTarget != null) {
            targetId = onlineTarget.getUniqueId();
            targetName = onlineTarget.getName();
        } else {
            OfflinePlayer offlineTarget = Bukkit.getOfflinePlayer(args[2]);

            if (!offlineTarget.hasPlayedBefore() && !offlineTarget.isOnline()) {
                messages.send(sender, "player-not-found", "player", args[2]);
                return;
            }

            targetId = offlineTarget.getUniqueId();
            targetName = offlineTarget.getName() == null ? args[2] : offlineTarget.getName();
        }

        boolean permanent = false;
        long minutes = config.getDefaultBanMinutes();

        if (args.length == 4) {
            String value = args[3].toLowerCase(Locale.ROOT);

            if (value.equals("forever") || value.equals("навсегда")) {
                permanent = true;
            } else {
                try {
                    minutes = Long.parseLong(value);
                } catch (NumberFormatException exception) {
                    messages.send(sender, "usage", "usage", "/duel admin ban [ник] [минуты|forever]");
                    return;
                }

                if (minutes <= 0) {
                    messages.send(sender, "usage", "usage", "/duel admin ban [ник] [минуты|forever]");
                    return;
                }
            }
        }

        long expiresAt = permanent
                ? Long.MAX_VALUE
                : System.currentTimeMillis() + minutes * 60_000L;

        if (onlineTarget != null && duels.isInDuel(onlineTarget)) {
            duels.kickPlayer(onlineTarget, sender);
        }

        database.banDuelPlayer(targetId, targetName, expiresAt);
        String time = duels.formatBanRemaining(targetId);
        messages.send(sender, "admin-ban-success", "player", targetName, "time", time);

        if (onlineTarget != null) {
            messages.send(onlineTarget, "admin-ban-target", "time", time);
        }
    }

    private void handleUnban(CommandSender sender, String[] args) {
        if (args.length != 3) {
            messages.send(sender, "usage", "usage", "/duel admin unban [ник]");
            return;
        }

        Player onlineTarget = Bukkit.getPlayerExact(args[2]);
        UUID targetId;
        String targetName;

        if (onlineTarget != null) {
            targetId = onlineTarget.getUniqueId();
            targetName = onlineTarget.getName();
        } else {
            OfflinePlayer offlineTarget = Bukkit.getOfflinePlayer(args[2]);
            targetId = offlineTarget.getUniqueId();
            targetName = offlineTarget.getName() == null ? args[2] : offlineTarget.getName();
        }

        database.unbanDuelPlayer(targetId).whenComplete((removed, throwable) -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!plugin.isEnabled()) {
                    return;
                }

                if (throwable != null) {
                    plugin.getLogger().log(Level.SEVERE, "Не удалось разбанить игрока " + targetName, throwable);
                    messages.send(sender, "config-error");
                    return;
                }

                if (Boolean.TRUE.equals(removed)) {
                    messages.send(sender, "admin-unban-success", "player", targetName);
                } else {
                    messages.send(sender, "admin-unban-not-found", "player", targetName);
                }
            });
        });
    }

    private void handleHealth(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "usage", "usage", "/duel admin health");
            return;
        }

        int totalArenas = arenas.getArenas().size();
        int configuredArenas = 0;
        int busyArenas = 0;

        for (Arena arena : arenas.getArenas()) {
            if (arena.isConfigured()) {
                configuredArenas++;
            }

            if (arena.isBusy()) {
                busyArenas++;
            }
        }

        messages.send(sender, "health-header");
        messages.send(sender, "health-uptime", "time", formatUptime(plugin.getUptimeSeconds()));
        messages.send(sender, "health-arenas",
                "total", Integer.toString(totalArenas),
                "configured", Integer.toString(configuredArenas),
                "busy", Integer.toString(busyArenas));
        messages.send(sender, "health-duels",
                "duels", Integer.toString(duels.getActiveDuelCount()),
                "queues", Integer.toString(duels.getQueueCount()));
        messages.send(sender, "health-bans", "bans", Integer.toString(database.getActiveDuelBans()));
        messages.send(sender, "health-database",
                "status", messages.raw(database.isAvailable() ? "health-status-online" : "health-status-offline"));
        messages.send(sender, "health-tps", "tps", String.format(Locale.ROOT, "%.1f", Bukkit.getTPS()[0]));
    }

    private String formatUptime(long totalSeconds) {
        long days = totalSeconds / 86400L;
        long hours = (totalSeconds % 86400L) / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;

        if (days > 0) {
            return days + " д " + hours + " ч";
        }

        if (hours > 0) {
            return hours + " ч " + minutes + " мин";
        }

        return minutes + " мин";
    }

    private void handleReload(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "usage", "usage", "/duel admin reload");
            return;
        }

        if (duels.hasActiveDuels()) {
            messages.send(sender, "reload-busy");
            return;
        }

        try {
            plugin.reloadPluginConfig();
            messages.send(sender, "reload-success");
        } catch (Exception exception) {
            plugin.getLogger().log(Level.SEVERE, "Не удалось перезагрузить конфигурацию LwDuel", exception);
            messages.send(sender, "reload-error");
        }
    }

    private List<String> filter(List<String> values, String prefix) {
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        List<String> filtered = new ArrayList<>();

        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                filtered.add(value);
            }
        }

        return filtered;
    }
}
