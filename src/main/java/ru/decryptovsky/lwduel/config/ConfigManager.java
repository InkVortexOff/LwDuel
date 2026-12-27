package ru.decryptovsky.lwduel.config;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.decryptovsky.lwduel.LwDuel;
import ru.decryptovsky.lwduel.arena.Arena;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ConfigManager {

    private static final Pattern ARENA_NAME_PATTERN = Pattern.compile("[\\p{L}\\p{N}_-]{1,32}");

    private final LwDuel plugin;
    private final Path configFile;
    private YamlConfiguration configuration;

    public ConfigManager(LwDuel plugin) {
        this.plugin = plugin;
        this.configFile = plugin.getDataFolder().toPath().resolve("config.yml");
    }

    public void load() throws IOException {
        if (Files.notExists(configFile)) {
            plugin.saveResource("config.yml", false);
        }

        YamlConfiguration loaded = new YamlConfiguration();
        loaded.options().parseComments(true);

        try (Reader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
            loaded.load(reader);
        } catch (InvalidConfigurationException exception) {
            throw new IOException("Некорректный config.yml", exception);
        }

        this.configuration = loaded;
        mergeDefaults();
    }

    private void mergeDefaults() {
        try (InputStream stream = plugin.getResource("config.yml")) {
            if (stream == null) {
                return;
            }

            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));

            boolean changed = false;

            for (String key : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(key) || configuration.isSet(key)) {
                    continue;
                }

                configuration.set(key, defaults.get(key));
                changed = true;
            }

            if (changed) {
                save();
            }
        } catch (IOException exception) {
            plugin.getLogger().warning("Не удалось дополнить config.yml новыми ключами: " + exception.getMessage());
        }
    }

    public void save() throws IOException {
        if (configuration == null) {
            return;
        }

        Files.createDirectories(configFile.getParent());

        try (Writer writer = Files.newBufferedWriter(configFile, StandardCharsets.UTF_8)) {
            writer.write(configuration.saveToString());
        }
    }

    public String getString(String path, String defaultValue) {
        return configuration.getString(path, defaultValue);
    }

    public int getInt(String path, int defaultValue) {
        return configuration.getInt(path, defaultValue);
    }

    public int getCountdownSeconds() {
        return Math.max(0, Math.min(60, getInt("countdown-seconds", 5)));
    }

    public int getChallengeExpireSeconds() {
        return Math.max(1, Math.min(3600, getInt("challenge-expire-seconds", 60)));
    }

    public int getEloStarting() {
        return Math.max(0, Math.min(100000, getInt("elo.starting", 1000)));
    }

    public int getEloKFactor() {
        return Math.max(1, Math.min(100, getInt("elo.k-factor", 32)));
    }

    public int getEloMinimum() {
        return Math.max(0, Math.min(100000, getInt("elo.minimum", 0)));
    }

    public int getDefaultBanMinutes() {
        return Math.max(1, Math.min(525600, getInt("duel-bans.default-minutes", 60)));
    }

    public List<String> getStringList(String path) {
        return configuration.getStringList(path);
    }

    public boolean isQueueBroadcastEnabled() {
        return configuration.getBoolean("queue-broadcast.enabled", true);
    }

    public String getPostDuelMode() {
        return getString("post-duel.mode", "return").toLowerCase(Locale.ROOT);
    }

    public Location getPostDuelExit() {
        return readLocation(configuration.getConfigurationSection("post-duel.exit"));
    }

    public boolean setPostDuelExit(Location location) {
        writeLocation(configuration, "post-duel.exit", location);
        configuration.set("post-duel.mode", "exit");

        try {
            save();
            return true;
        } catch (IOException exception) {
            plugin.getComponentLogger().error("Не удалось сохранить точку выхода после дуэли", exception);
            return false;
        }
    }

    public boolean clearPostDuelExit() {
        configuration.set("post-duel.exit", null);
        configuration.set("post-duel.mode", "return");

        try {
            save();
            return true;
        } catch (IOException exception) {
            plugin.getComponentLogger().error("Не удалось удалить точку выхода после дуэли", exception);
            return false;
        }
    }

    public String getFillerMaterialName() {
        return getString("gui.filler-material", "GRAY_STAINED_GLASS_PANE");
    }

    public List<Arena> loadArenas() {
        List<Arena> arenas = new ArrayList<>();
        ConfigurationSection root = configuration.getConfigurationSection("arenas");

        if (root == null) {
            return arenas;
        }

        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);

            if (section == null) {
                continue;
            }

            String displayName = section.getString("display-name", key);
            String worldName = section.getString("world");
            Location spawn1 = readLocation(section.getConfigurationSection("spawn1"));
            Location spawn2 = readLocation(section.getConfigurationSection("spawn2"));
            arenas.add(new Arena(key, displayName, worldName, spawn1, spawn2));
        }

        return arenas;
    }

    public boolean createArena(String name, String worldName) {
        String path = "arenas." + name;

        if (configuration.isConfigurationSection(path)) {
            return false;
        }

        ConfigurationSection section = configuration.createSection(path);
        section.set("display-name", name);
        section.set("status", "FREE");

        if (worldName != null && !worldName.isBlank()) {
            section.set("world", worldName);
        }

        try {
            save();
        } catch (IOException exception) {
            plugin.getComponentLogger().error("Не удалось сохранить конфигурацию арен", exception);
            return false;
        }

        return true;
    }

    public boolean deleteArena(Arena arena) {
        configuration.set("arenas." + arena.getConfigKey(), null);

        try {
            save();
            return true;
        } catch (IOException exception) {
            plugin.getComponentLogger().error("Не удалось удалить арену из конфигурации", exception);
            return false;
        }
    }

    public boolean saveArena(Arena arena) {
        String path = "arenas." + arena.getConfigKey();
        ConfigurationSection section = configuration.getConfigurationSection(path);

        if (section == null) {
            section = configuration.createSection(path);
        }

        section.set("display-name", arena.getDisplayName());
        section.set("status", arena.isBusy() ? "IN_BATTLE" : "FREE");
        section.set("world", arena.getWorldName());
        writeLocation(section, "spawn1", arena.getSpawn1());
        writeLocation(section, "spawn2", arena.getSpawn2());

        try {
            save();
            return true;
        } catch (IOException exception) {
            plugin.getComponentLogger().error("Не удалось сохранить арену " + arena.getConfigKey(), exception);
            return false;
        }
    }

    public void updateArenaStatus(Arena arena) {
        String path = "arenas." + arena.getConfigKey() + ".status";
        configuration.set(path, arena.isBusy() ? "IN_BATTLE" : "FREE");

        try {
            save();
        } catch (IOException exception) {
            plugin.getComponentLogger().error("Не удалось сохранить статус арены " + arena.getConfigKey(), exception);
        }
    }

    public static boolean isValidArenaName(String name) {
        return name != null && ARENA_NAME_PATTERN.matcher(name).matches();
    }

    private Location readLocation(ConfigurationSection section) {
        if (section == null) {
            return null;
        }

        String worldName = section.getString("world");

        if (worldName == null) {
            return null;
        }

        World world = Bukkit.getWorld(worldName);

        if (world == null) {
            return null;
        }

        return new Location(
                world,
                section.getDouble("x"),
                section.getDouble("y"),
                section.getDouble("z"),
                (float) section.getDouble("yaw"),
                (float) section.getDouble("pitch")
        );
    }

    private void writeLocation(ConfigurationSection section, String key, Location location) {
        if (location == null || location.getWorld() == null) {
            section.set(key, null);
            return;
        }

        ConfigurationSection spawn = section.createSection(key);
        spawn.set("world", location.getWorld().getName());
        spawn.set("x", location.getX());
        spawn.set("y", location.getY());
        spawn.set("z", location.getZ());
        spawn.set("yaw", location.getYaw());
        spawn.set("pitch", location.getPitch());
    }
}
