package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Turns findings into a flags.log line (always), a shadow count, and a staff alert when AlertPolicy allows it.
 * Lag-suspect findings are logged and counted separately. There is no punishment path.
 */
public final class ViolationManager implements FindingSink {

    private final AquaGuard plugin;
    private final Map<String, LongAdder> unalertedCounts = new ConcurrentHashMap<>();
    private final Map<String, Map<UUID, Long>> recent = new HashMap<>();
    private final Map<String, Long> pausedUntil = new HashMap<>();

    public ViolationManager(AquaGuard plugin) { this.plugin = plugin; }

    @Override
    public synchronized void onFinding(Check check, PlayerData data, Finding f) {
        long now = System.currentTimeMillis();
        String name = check.name();
        CheckSettings s = plugin.checks().settings(name);
        var cfg = plugin.getConfig();

        int vl = data.addVl(name);
        String caseId = data.touchCase(now);
        String effective;

        if (AlertPolicy.eligibleForAlert(f, s)) {
            if (pausedUntil.getOrDefault(name, 0L) > now) {
                effective = "muted";
            } else if (breakerTrips(name, data.uuid(), now)) {
                long pauseMs = cfg.getLong("circuit-breaker.pause-minutes", 15) * 60_000L;
                pausedUntil.put(name, now + pauseMs);
                effective = "muted";
                plugin.alerts().alert(
                        "&eMany players flagged &b" + name + " &eat once - alerts for it paused (likely a lag/server issue).",
                        "Many players flagged **" + name + "** at once. Alerts paused for " + (pauseMs / 60000)
                                + " min (likely a lag or server issue, not cheaters).");
            } else {
                effective = "alert";
            }
        } else {
            effective = (s != null && s.alerts() && f.lagSuspect()) ? "lag-suspect" : "shadow";
        }
        if (!effective.equals("alert") && !effective.equals("muted")) {
            unalertedCounts.computeIfAbsent(name, k -> new LongAdder()).increment();
        }

        plugin.flagLog().log(String.join(" | ",
                Instant.ofEpochMilli(now).toString(), caseId, data.name(), data.uuid().toString(), name,
                f.severity().name(), effective, "vl=" + vl, "ping=" + data.ping() + "ms", f.info()));

        if (!effective.equals("alert")) return;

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
    }

    @Override
    public void onCheckError(String check, Throwable t) {
        plugin.recordInternalError(check, t);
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

    public synchronized Map<String, Long> pausedChecks() {
        long now = System.currentTimeMillis();
        Map<String, Long> out = new TreeMap<>();
        pausedUntil.forEach((k, v) -> { if (v > now) out.put(k, v); });
        return out;
    }

    /** Findings that were not alerted (shadow or lag-suspect), per check. */
    public Map<String, Long> shadowCounts() {
        Map<String, Long> out = new TreeMap<>();
        unalertedCounts.forEach((k, v) -> out.put(k, v.sum()));
        return out;
    }
}
