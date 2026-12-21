package com.aquamc.aquaguard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Sends flags to staff in-game and to a Discord channel through a webhook. */
public final class AlertManager {

    private final AquaGuard plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    /** Staff who turned alerts OFF for themselves. */
    private final Set<UUID> muted = ConcurrentHashMap.newKeySet();

    public AlertManager(AquaGuard plugin) {
        this.plugin = plugin;
    }

    public boolean toggle(UUID uuid) {
        if (muted.remove(uuid)) return true;   // now ON
        muted.add(uuid);
        return false;                          // now OFF
    }

    /** @param plain message without color codes, used for Discord. */
    public void alert(String ingame, String plain) {
        // In-game (must run on the main thread)
        String prefix = plugin.getConfig().getString("alerts.prefix", "&b&lAquaGuard &8» ");
        Component msg = LegacyComponentSerializer.legacyAmpersand().deserialize(prefix + ingame);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.hasPermission("aquaguard.alerts") && !muted.contains(p.getUniqueId())) {
                    p.sendMessage(msg);
                }
            }
            Bukkit.getConsoleSender().sendMessage(msg);
        });

        // Discord (async, never blocks the server)
        sendDiscord(plain);
    }

    private void sendDiscord(String text) {
        if (!plugin.getConfig().getBoolean("discord.enabled", false)) return;
        String url = plugin.getConfig().getString("discord.webhook-url", "");
        if (url == null || !url.startsWith("https://")) return;

        String username = plugin.getConfig().getString("discord.username", "AquaGuard");
        int color = plugin.getConfig().getInt("discord.color", 15158332);

        String json = "{\"username\":\"" + esc(username) + "\","
                + "\"embeds\":[{\"title\":\"AquaGuard Flag\","
                + "\"description\":\"" + esc(text) + "\","
                + "\"color\":" + color + "}]}";

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((res, err) -> {
            if (err != null) {
                plugin.getLogger().warning("Discord webhook failed: " + err.getMessage());
            } else if (res.statusCode() >= 300) {
                plugin.getLogger().warning("Discord webhook returned HTTP " + res.statusCode());
            }
        });
    }

    private static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c < 0x20 ? " " : String.valueOf(c));
            }
        }
        return sb.toString();
    }
}
