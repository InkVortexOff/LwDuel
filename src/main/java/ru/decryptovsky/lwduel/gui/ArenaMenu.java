package ru.decryptovsky.lwduel.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import ru.decryptovsky.lwduel.arena.Arena;
import ru.decryptovsky.lwduel.arena.ArenaManager;
import ru.decryptovsky.lwduel.config.ConfigManager;
import ru.decryptovsky.lwduel.config.MessageService;
import ru.decryptovsky.lwduel.duel.DuelManager;

import java.util.ArrayList;
import java.util.List;

public final class ArenaMenu implements Listener {

    private static final int MENU_SIZE = 54;

    private final ConfigManager config;
    private final MessageService messages;
    private final ArenaManager arenas;
    private final DuelManager duels;

    public ArenaMenu(ConfigManager config, MessageService messages, ArenaManager arenas, DuelManager duels) {
        this.config = config;
        this.messages = messages;
        this.arenas = arenas;
        this.duels = duels;
    }

    public void open(Player player) {
        ArenaMenuHolder holder = new ArenaMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, MENU_SIZE, messages.parsedNoItalic("gui-title"));
        holder.setInventory(inventory);

        ItemStack filler = createFiller();
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            inventory.setItem(slot, filler.clone());
        }

        List<Arena> arenaList = arenas.getArenas();

        if (arenaList.isEmpty()) {
            inventory.setItem(22, createEmptyItem());
        } else {
            int slot = 0;

            for (Arena arena : arenaList) {
                if (slot >= MENU_SIZE) {
                    break;
                }

                inventory.setItem(slot, createArenaItem(arena));
                holder.bind(slot, arena);
                slot++;
            }
        }

        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory topInventory = event.getView().getTopInventory();

        if (!(topInventory.getHolder() instanceof ArenaMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (event.getClickedInventory() != topInventory) {
            return;
        }

        Arena arena = holder.getArena(event.getRawSlot());

        if (arena == null) {
            return;
        }

        if (!player.hasPermission("lwduel.player.gui")) {
            messages.send(player, "no-permission");
            player.closeInventory();
            return;
        }

        player.closeInventory();

        if (!arena.isConfigured()) {
            messages.send(player, "arena-not-configured", "arena", arena.getDisplayName());
            return;
        }

        if (arena.isBusy()) {
            messages.send(player, "arena-busy", "arena", arena.getDisplayName());
            return;
        }

        duels.joinQueue(player, arena);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ArenaMenuHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack createArenaItem(Arena arena) {
        Material material;

        if (!arena.isConfigured()) {
            material = Material.BARRIER;
        } else if (arena.isBusy()) {
            material = Material.REDSTONE_BLOCK;
        } else {
            material = Material.DIAMOND_SWORD;
        }

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(createArenaName(arena));
        meta.lore(createArenaLore(arena));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private Component createArenaName(Arena arena) {
        if (!arena.isConfigured()) {
            return messages.parsedNoItalic("gui-unconfigured-name", "arena", arena.getDisplayName());
        }

        if (arena.isBusy()) {
            return messages.parsedNoItalic("gui-busy-name", "arena", arena.getDisplayName());
        }

        return messages.parsedNoItalic("gui-arena-name", "arena", arena.getDisplayName());
    }

    private List<Component> createArenaLore(Arena arena) {
        List<Component> lore = new ArrayList<>();
        lore.add(messages.parsedNoItalic("gui-lore-name", "arena", arena.getDisplayName()));
        lore.add(messages.parsedNoItalic("gui-lore-world",
                "world", arena.getWorldName() == null ? "—" : arena.getWorldName()));

        if (!arena.isConfigured()) {
            lore.add(messages.parsedNoItalic("gui-lore-not-configured"));
            lore.add(messages.parsedNoItalic("gui-lore-unavailable"));
            return lore;
        }

        if (arena.isBusy()) {
            lore.add(messages.parsedNoItalic("gui-lore-status-busy"));
        } else {
            lore.add(messages.parsedNoItalic("gui-lore-status-free"));
            lore.add(messages.parsedNoItalic("gui-lore-configured"));
            lore.add(messages.parsedNoItalic("gui-lore-click"));
            return lore;
        }

        lore.add(messages.parsedNoItalic("gui-lore-configured"));
        lore.add(messages.parsedNoItalic("gui-lore-unavailable"));
        return lore;
    }

    private ItemStack createFiller() {
        Material material = Material.matchMaterial(config.getFillerMaterialName());
        ItemStack item = new ItemStack(material == null || !material.isItem() ? Material.GRAY_STAINED_GLASS_PANE : material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.empty());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createEmptyItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(messages.parsedNoItalic("gui-empty-name"));
        meta.lore(List.of(messages.parsedNoItalic("gui-empty-lore")));
        item.setItemMeta(meta);
        return item;
    }
}
