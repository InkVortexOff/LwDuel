package ru.decryptovsky.lwduel.arena;

import org.bukkit.Location;
import ru.decryptovsky.lwduel.LwDuel;
import ru.decryptovsky.lwduel.config.ConfigManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ArenaManager {

    private final LwDuel plugin;
    private final ConfigManager config;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();

    public ArenaManager(LwDuel plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void reload() {
        arenas.clear();

        for (Arena arena : config.loadArenas()) {
            arenas.put(arena.getConfigKey().toLowerCase(Locale.ROOT), arena);
        }
    }

    public Arena getArena(String name) {
        if (name == null) {
            return null;
        }

        return arenas.get(name.toLowerCase(Locale.ROOT));
    }

    public List<Arena> getArenas() {
        return new ArrayList<>(arenas.values());
    }

    public boolean exists(String name) {
        return name != null && arenas.containsKey(name.toLowerCase(Locale.ROOT));
    }

    public Arena getFirstFreeConfiguredArena() {
        for (Arena arena : arenas.values()) {
            if (!arena.isBusy() && arena.isConfigured()) {
                return arena;
            }
        }

        return null;
    }

    public Arena createArena(String name, String worldName) {
        if (exists(name) || !config.createArena(name, worldName)) {
            return null;
        }

        Arena arena = new Arena(name, name, worldName, null, null);
        arenas.put(name.toLowerCase(Locale.ROOT), arena);
        return arena;
    }

    public boolean setWorld(Arena arena, String worldName) {
        arena.setWorldName(worldName);
        return config.saveArena(arena);
    }

    public boolean deleteArena(Arena arena) {
        if (!config.deleteArena(arena)) {
            return false;
        }

        arenas.remove(arena.getConfigKey().toLowerCase(Locale.ROOT));
        return true;
    }

    public boolean setSpawn(Arena arena, int number, Location location) {
        if (number == 1) {
            arena.setSpawn1(location.clone());
        } else {
            arena.setSpawn2(location.clone());
        }

        return config.saveArena(arena);
    }

    public void setBusy(Arena arena, boolean busy) {
        arena.setBusy(busy);
        config.updateArenaStatus(arena);
    }

    public LwDuel getPlugin() {
        return plugin;
    }
}
