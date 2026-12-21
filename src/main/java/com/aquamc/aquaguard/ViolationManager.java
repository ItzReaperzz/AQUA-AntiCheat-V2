package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;
import org.bukkit.Bukkit;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Turns findings into: a log line (always), an alert (alert mode, with cooldown and circuit breaker),
 * and an optional punishment (only for punishable checks at HIGH severity).
 */
public final class ViolationManager {

    private final AquaGuard plugin;
    /** check -> (player -> last flag time), used by the circuit breaker. */
    private final Map<String, Map<UUID, Long>> recent = new HashMap<>();
    private final Map<String, Long> pausedUntil = new HashMap<>();

    public ViolationManager(AquaGuard plugin) {
        this.plugin = plugin;
    }

    public synchronized Map<String, Long> pausedChecks() {
        long now = System.currentTimeMillis();
        Map<String, Long> out = new HashMap<>();
        pausedUntil.forEach((k, v) -> { if (v > now) out.put(k, v); });
        return out;
    }

    private boolean breakerTrips(String check, UUID id, long now) {
        var c = plugin.getConfig();
        long window = c.getLong("circuit-breaker.window-seconds", 120) * 1000L;
        Map<UUID, Long> m = recent.computeIfAbsent(check, k -> new HashMap<>());
        m.put(id, now);
        m.values().removeIf(t -> now - t > window);
        int need = Math.max(c.getInt("circuit-breaker.min-players", 4),
                (int) Math.ceil(c.getDouble("circuit-breaker.online-fraction", 0.4) * Math.max(1, plugin.onlineCount())));
        return m.size() >= need;
    }

    public synchronized void flag(Check check, PlayerData data, Finding f) {
        long now = System.currentTimeMillis();
        String name = check.name();
        var cfg = plugin.getConfig();

        int vl = data.addVl(name);
        String caseId = data.touchCase(now);
        boolean alertMode = plugin.checks().mode(check).equals("alert");
        String effective = "shadow";

        if (alertMode) {
            effective = "alert";
            if (pausedUntil.getOrDefault(name, 0L) > now) {
                effective = "muted";
            } else if (breakerTrips(name, data.uuid(), now)) {
                long pauseMs = cfg.getLong("circuit-breaker.pause-minutes", 15) * 60_000L;
                pausedUntil.put(name, now + pauseMs);
                effective = "muted";
                plugin.alerts().alert(
                        "&eMany players flagged &b" + name + " &eat once - alerts for it paused (likely a lag/server issue).",
                        "Many players flagged **" + name + "** at once. Alerts for this check are paused for "
                                + (pauseMs / 60000) + " min (likely a lag or server issue, not cheaters).");
            }
        }

        plugin.flagLog().log(String.join(" | ",
                Instant.ofEpochMilli(now).toString(), caseId, data.name(), data.uuid().toString(), name,
                f.severity().name(), effective, "vl=" + vl, "ping=" + data.ping() + "ms", f.info()));

        if (!effective.equals("alert")) return;

        // Alert policy: alert again only after the cooldown, or immediately if severity rose.
        long cooldown = cfg.getLong("alerts.cooldown-seconds", 30) * 1000L;
        long[] last = data.lastAlert.get(name);
        boolean due = last == null || f.severity().ordinal() > last[1] || now - last[0] >= cooldown;
        int every = Math.max(1, cfg.getInt("alerts.every", 1));
        if (due && vl % every == 0) {
            data.lastAlert.put(name, new long[]{now, f.severity().ordinal()});
            String ingame = "&f" + data.name() + " &7failed &b" + name + " &8[&c" + f.severity() + "&8] &8(&c" + vl
                    + " VL&8) &7" + f.info() + " &8#" + caseId;
            String plain = "**" + data.name() + "** failed **" + name + "** [" + f.severity() + "] (VL " + vl + ") - "
                    + f.info() + "\nCase `" + caseId + "` | finding #" + data.caseFindings() + " | ping " + data.ping() + " ms";
            plugin.alerts().alert(ingame, plain);
        }

        if (cfg.getBoolean("punishments.enabled", false)
                && plugin.checks().punishable(check)
                && f.severity() == Severity.HIGH
                && vl >= cfg.getInt("punishments.violations", 15)) {
            String cmd = cfg.getString("punishments.command", "");
            if (cmd != null && !cmd.isBlank()) {
                String run = cmd.replace("{player}", data.name())
                        .replace("{check}", name)
                        .replace("{vl}", String.valueOf(vl));
                Bukkit.getScheduler().runTask(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), run));
            }
        }
    }
}
