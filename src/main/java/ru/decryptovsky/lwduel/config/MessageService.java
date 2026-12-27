package ru.decryptovsky.lwduel.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;

public final class MessageService {

    private final ConfigManager config;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    public MessageService(ConfigManager config) {
        this.config = config;
    }

    public Component prefix() {
        return miniMessage.deserialize(config.getString("prefix", ""));
    }

    public String raw(String key) {
        return config.getString("messages." + key, "<red>Сообщение '" + key + "' не найдено.</red>");
    }

    public Component parsed(String key, String... placeholders) {
        return parse(raw(key), placeholders);
    }

    public Component parsedNoItalic(String key, String... placeholders) {
        return parsed(key, placeholders).decoration(TextDecoration.ITALIC, false);
    }

    public Component message(String key, String... placeholders) {
        return prefix().append(parsed(key, placeholders));
    }

    public Component messageNoItalic(String key, String... placeholders) {
        return prefix().append(parsedNoItalic(key, placeholders));
    }

    public void send(CommandSender sender, String key, String... placeholders) {
        sender.sendMessage(message(key, placeholders));
    }

    public Component parse(String rawText, String... placeholders) {
        if (placeholders.length == 0) {
            return miniMessage.deserialize(rawText);
        }

        List<TagResolver> resolvers = new ArrayList<>();

        for (int index = 0; index + 1 < placeholders.length; index += 2) {
            resolvers.add(Placeholder.unparsed(placeholders[index], placeholders[index + 1]));
        }

        return miniMessage.deserialize(rawText, TagResolver.resolver(resolvers));
    }
}
