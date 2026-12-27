package ru.decryptovsky.lwduel;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import ru.decryptovsky.lwduel.arena.ArenaManager;
import ru.decryptovsky.lwduel.command.DuelCommand;
import ru.decryptovsky.lwduel.config.ConfigManager;
import ru.decryptovsky.lwduel.config.MessageService;
import ru.decryptovsky.lwduel.database.DatabaseManager;
import ru.decryptovsky.lwduel.duel.DuelManager;
import ru.decryptovsky.lwduel.gui.ArenaMenu;
import ru.decryptovsky.lwduel.hud.DuelHud;
import ru.decryptovsky.lwduel.listener.DuelListener;

import java.io.IOException;
import java.util.List;
import java.util.logging.Level;

public final class LwDuel extends JavaPlugin {

    private static final List<String> STARTUP_MESSAGES = List.of(
            "<yellow>  _       _       _____                  _   </yellow>",
            "<gold> | |     | |     |  __ \\                | |  </gold>",
            "<yellow> | |     | |  _  | |  | |_   _  ___  ___| |  </yellow>",
            "<gold> | |     | | / \\ | |  | | | | |/ _ \\/ __| |  </gold>",
            "<yellow> | |____ \\ \\/   \\/ |__| | |_| |  __/\\__ \\ |  </yellow>",
            "<gold> |______| \\__/ \\_/_____/ \\__,_|\\___||___/_|  </gold>",
            "",
            "<gray>⎰ <gold>LwDuel</gold> <gray>⎱</gray> <green>● Плагин был успешно активирован!</green>",
            "<gray>⎰ <gold>LwDuel</gold> <gray>⎱</gray> <aqua>● Разработчик: decryptovsky</aqua>",
            "<gray>⎰ <gold>LwDuel</gold> <gray>⎱</gray> <yellow>● Версия плагина: 1.0.0</yellow>",
            "<gray>⎰ <gold>LwDuel</gold> <gray>⎱</gray> <light_purple>● Загрузка арен, базы данных SQLite и конфигурации завершена.</light_purple>"
    );

    private static final String SHUTDOWN_MESSAGE =
            "<gray>⎰ <gold>LwDuel</gold> <gray>⎱</gray> <red>● Плагин успешно деактивирован!</red>";

    private ConfigManager configManager;
    private MessageService messageService;
    private DatabaseManager databaseManager;
    private ArenaManager arenaManager;
    private DuelManager duelManager;
    private DuelHud duelHud;
    private ArenaMenu arenaMenu;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final long startedAt = System.currentTimeMillis();

    @Override
    public void onEnable() {
        try {
            this.configManager = new ConfigManager(this);
            this.configManager.load();
        } catch (IOException exception) {
            getLogger().log(Level.SEVERE, "Не удалось загрузить config.yml", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.messageService = new MessageService(configManager);
        this.databaseManager = new DatabaseManager(this);

        try {
            this.databaseManager.initialize(configManager.getEloStarting());
        } catch (Exception exception) {
            getLogger().log(Level.SEVERE, "Не удалось инициализировать базу данных SQLite", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.arenaManager = new ArenaManager(this, configManager);
        this.arenaManager.reload();

        this.duelHud = new DuelHud(this, messageService);
        this.duelManager = new DuelManager(this, configManager, messageService, arenaManager, databaseManager, duelHud);
        this.arenaMenu = new ArenaMenu(configManager, messageService, arenaManager, duelManager);

        DuelCommand duelCommand = new DuelCommand(
                this,
                configManager,
                messageService,
                arenaManager,
                duelManager,
                databaseManager,
                arenaMenu
        );

        PluginCommand command = getCommand("duel");

        if (command == null) {
            getLogger().severe("Команда /duel не зарегистрирована в plugin.yml");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        command.setExecutor(duelCommand);
        command.setTabCompleter(duelCommand);

        getServer().getPluginManager().registerEvents(new DuelListener(messageService, duelManager), this);
        getServer().getPluginManager().registerEvents(arenaMenu, this);

        sendStartupMessages();
    }

    @Override
    public void onDisable() {
        if (duelManager != null) {
            duelManager.shutdown();
        }

        if (databaseManager != null) {
            databaseManager.shutdown();
        }

        getServer().getConsoleSender().sendMessage(miniMessage.deserialize(SHUTDOWN_MESSAGE));
    }

    public long getUptimeSeconds() {
        return Math.max(0, (System.currentTimeMillis() - startedAt) / 1000L);
    }

    public void reloadPluginConfig() throws IOException {
        configManager.load();
        arenaManager.reload();
        duelManager.onConfigReload();
    }

    private void sendStartupMessages() {
        for (String line : STARTUP_MESSAGES) {
            Component component = line.isEmpty() ? Component.empty() : miniMessage.deserialize(line);
            getServer().getConsoleSender().sendMessage(component);
        }
    }
}
