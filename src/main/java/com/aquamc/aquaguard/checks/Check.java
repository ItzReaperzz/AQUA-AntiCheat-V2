package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.EventLog;
import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Severity;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Base class for every detection. Checks are pure logic over one client tick or event log (no Bukkit or
 * PacketEvents), which keeps them unit-testable. Every check reads its own thresholds and named parameters
 * from config.yml, so each check can be tuned on its own.
 */
public abstract class Check {

    /** Events newer than a cursor. prev = the cursor before them (Long.MIN_VALUE if none). */
    protected record Fresh(long prev, List<Long> times) { }

    private final String name;
    private final Supplier<Thresholds> thresholds;
    private final Supplier<Map<String, Double>> params;

    protected Check(String name, Supplier<Thresholds> thresholds) {
        this(name, thresholds, () -> Map.of());
    }

    protected Check(String name, Supplier<Thresholds> thresholds, Supplier<Map<String, Double>> params) {
        this.name = name;
        this.thresholds = thresholds;
        this.params = params;
    }

    public String name() { return name; }

    /** Tick-based checks override this. Event-based checks override evaluate(). */
    public Finding onTick(PlayerData data, TickContext ctx, long now, boolean ok) { return null; }

    /**
     * Called at every client tick end. ok=false means lag or an untrusted tick stream: checks that depend on
     * timing must return nothing (and should still advance their cursors so lag bursts are never judged later).
     */
    public List<Finding> evaluate(PlayerData data, TickContext ctx, long now, boolean ok) {
        Finding f = onTick(data, ctx, now, ok);
        return f == null ? List.of() : List.of(f);
    }

    public List<Finding> afterTick(PlayerData data, long now) { return List.of(); }

    /** Called (main thread) when a pearl / wind charge is launched by this player. */
    public List<Finding> onLaunch(PlayerData data, long now) { return List.of(); }

    /** A named numeric parameter from config.yml, or the given default. */
    protected double param(String key, double def) {
        Double v = params.get().get(key);
        return v == null ? def : v;
    }

    /** Counts one event in this check's window and returns a Finding once the LOW threshold is reached. */
    protected Finding finding(PlayerData data, String info, long now) {
        Thresholds t = thresholds.get();
        int count = data.counter(name).add(now, t.windowMs());
        Severity sev = t.severity(count);
        if (sev == null) return null;
        return new Finding(sev, info + " (" + count + " in " + (t.windowMs() / 1000) + "s)");
    }

    /** Events logged since this check last looked at this log. The cursor advances even when judging is skipped. */
    protected Fresh fresh(PlayerData data, EventLog log, String key) {
        long prev = data.cursor(key);
        List<Long> times = log.since(prev);
        if (!times.isEmpty()) data.setCursor(key, times.get(times.size() - 1));
        return new Fresh(prev, times);
    }

    /** Gaps between consecutive fresh events that are shorter than minGap (ms). */
    protected static List<Long> gapsBelow(Fresh f, long minGap) {
        List<Long> out = new ArrayList<>();
        long prev = f.prev();
        boolean has = prev != Long.MIN_VALUE;
        for (long t : f.times()) {
            if (has && t - prev < minGap) out.add(t - prev);
            prev = t;
            has = true;
        }
        return out;
    }
}
