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
 * Base class for every detection. Checks are pure logic over ticks, events or heartbeats (no Bukkit or
 * PacketEvents), so they are unit-testable. Thresholds and named parameters come from config.yml.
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

    /**
     * True when this check's evidence depends on packet arrival or main-thread event timing. Such checks
     * still run while the player's ping is high, but their findings are marked lagSuspect.
     */
    public boolean lagSensitive() { return false; }

    public Finding onTick(PlayerData data, TickContext ctx, long now, boolean ok) { return null; }

    /** Called at every client tick end. ok=false means the tick stream or server health is not usable. */
    public List<Finding> evaluate(PlayerData data, TickContext ctx, long now, boolean ok) {
        Finding f = onTick(data, ctx, now, ok);
        return f == null ? List.of() : List.of(f);
    }

    public List<Finding> afterTick(PlayerData data, long now) { return List.of(); }

    /** Called (main thread) when a pearl / wind charge is launched by this player. */
    public List<Finding> onLaunch(PlayerData data, long now) { return List.of(); }

    /** Called every 100 ms by the server clock, whether or not the client sends tick markers. */
    public List<Finding> onHeartbeat(PlayerData data, long now) { return List.of(); }

    /** A named numeric parameter from config.yml, or the given default. */
    protected double param(String key, double def) {
        Double v = params.get().get(key);
        return v == null ? def : v;
    }

    /**
     * Counts one event in this check's window and returns a Finding once the LOW threshold is reached.
     * Lag-suspect findings use a separate counter, so bad-connection evidence never inflates normal severity.
     */
    protected Finding finding(PlayerData data, String info, long now) {
        Thresholds t = thresholds.get();
        boolean lag = lagSensitive() && data.lagSuspect();
        int count = data.counter(lag ? name + ":lag" : name).add(now, t.windowMs());
        Severity sev = t.severity(count);
        if (sev == null) return null;
        return new Finding(sev, info + " (" + count + " in " + (t.windowMs() / 1000) + "s)", lag);
    }

    /** Events logged since this check last looked at this log (by sequence number). Advances even when judging is skipped. */
    protected Fresh fresh(PlayerData data, EventLog log, String key) {
        long afterSeq = data.cursor(key);
        if (afterSeq == Long.MIN_VALUE) afterSeq = 0;
        long prevValue = data.cursor(key + "#value");
        List<EventLog.Seen> seen = log.sinceSeq(afterSeq);
        List<Long> times = new ArrayList<>(seen.size());
        for (EventLog.Seen e : seen) times.add(e.value());
        if (!seen.isEmpty()) {
            data.setCursor(key, seen.get(seen.size() - 1).seq());
            data.setCursor(key + "#value", times.get(times.size() - 1));
        }
        return new Fresh(prevValue, times);
    }

    /**
     * Gaps in server ticks between consecutive fresh events, keeping only gaps strictly below minTicks and
     * strictly above zero. A zero gap means both events landed in one server tick (bunching), which is not evidence.
     */
    protected static List<Long> gapsBelowTicks(Fresh f, long minTicks) {
        List<Long> out = new ArrayList<>();
        long prev = f.prev();
        boolean has = prev != Long.MIN_VALUE;
        for (long t : f.times()) {
            if (has) {
                long gap = t - prev;
                if (gap > 0 && gap < minTicks) out.add(gap);
            }
            prev = t;
            has = true;
        }
        return out;
    }

    /** Milliseconds to whole server ticks, rounded up (50 ms per tick). */
    protected static long msToTicks(double ms) {
        return (long) Math.ceil(ms / 50.0);
    }
}
