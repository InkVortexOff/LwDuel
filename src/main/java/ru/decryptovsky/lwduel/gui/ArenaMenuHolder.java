package ru.decryptovsky.lwduel.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import ru.decryptovsky.lwduel.arena.Arena;

import java.util.HashMap;
import java.util.Map;

public final class ArenaMenuHolder implements InventoryHolder {

    private final Map<Integer, Arena> arenas = new HashMap<>();
    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    public void bind(int slot, Arena arena) {
        arenas.put(slot, arena);
    }

    public Arena getArena(int slot) {
        return arenas.get(slot);
    }

    @Override
    public Inventory getInventory() {
        if (inventory == null) {
            throw new IllegalStateException("Инвентарь меню ещё не создан");
        }

        return inventory;
    }
}
