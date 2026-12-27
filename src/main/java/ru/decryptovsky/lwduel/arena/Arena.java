package ru.decryptovsky.lwduel.arena;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

public final class Arena {

    private final String configKey;
    private final String displayName;
    private String worldName;
    private Location spawn1;
    private Location spawn2;
    private boolean busy;

    public Arena(String configKey, String displayName, String worldName, Location spawn1, Location spawn2) {
        this.configKey = configKey;
        this.displayName = displayName;
        this.worldName = resolveWorldName(worldName, spawn1, spawn2);
        this.spawn1 = spawn1;
        this.spawn2 = spawn2;
    }

    public String getConfigKey() {
        return configKey;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getWorldName() {
        return worldName;
    }

    public void setWorldName(String worldName) {
        this.worldName = resolveWorldName(worldName, spawn1, spawn2);
    }

    public World getWorld() {
        return worldName == null ? null : Bukkit.getWorld(worldName);
    }

    public Location getSpawn1() {
        return spawn1;
    }

    public void setSpawn1(Location spawn1) {
        this.spawn1 = spawn1;
        adoptWorld(spawn1);
    }

    public Location getSpawn2() {
        return spawn2;
    }

    public void setSpawn2(Location spawn2) {
        this.spawn2 = spawn2;
        adoptWorld(spawn2);
    }

    public Location getSpawn(int number) {
        return number == 1 ? spawn1 : spawn2;
    }

    public boolean isConfigured() {
        return spawn1 != null && spawn2 != null
                && spawn1.getWorld() != null && spawn2.getWorld() != null
                && (worldName == null || getWorld() != null);
    }

    public boolean isBusy() {
        return busy;
    }

    public void setBusy(boolean busy) {
        this.busy = busy;
    }

    private void adoptWorld(Location location) {
        if (worldName != null) {
            return;
        }

        if (location != null && location.getWorld() != null) {
            worldName = location.getWorld().getName();
        }
    }

    private static String resolveWorldName(String worldName, Location spawn1, Location spawn2) {
        if (worldName != null && !worldName.isBlank()) {
            return worldName;
        }

        if (spawn1 != null && spawn1.getWorld() != null) {
            return spawn1.getWorld().getName();
        }

        if (spawn2 != null && spawn2.getWorld() != null) {
            return spawn2.getWorld().getName();
        }

        return null;
    }
}
