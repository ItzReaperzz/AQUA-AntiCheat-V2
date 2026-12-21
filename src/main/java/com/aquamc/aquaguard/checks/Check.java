package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Severity;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.List;
import java.util.function.Supplier;

/**
 * Base class for every detection. Checks are pure logic over one client tick (no Bukkit/PacketEvents),
 * which keeps them unit-testable. The framework only calls onTick when the tick markers are trusted
 * and the connection/server is stable ("ok").
 */
public abstract class Check {

    private final String name;
    private final Supplier<Thresholds> thresholds;

    protected Check(String name, Supplier<Thresholds> thresholds) {
        this.name = name;
        this.thresholds = thresholds;
    }

    public String name() { return name; }

    /** @param ok false when the player's lag or the server state makes timing evidence unreliable. */
    public abstract Finding onTick(PlayerData data, TickContext ctx, long now, boolean ok);

    /** Called right after onTick for checks that need extra resolution (e.g. matching server events). */
    public List<Finding> afterTick(PlayerData data, long now) { return List.of(); }

    /** Called (main thread) when a pearl / wind charge is launched by this player. */
    public List<Finding> onLaunch(PlayerData data, long now) { return List.of(); }

    /** Counts one event in this check's window and returns a Finding once the LOW threshold is reached. */
    protected Finding finding(PlayerData data, String info, long now) {
        Thresholds t = thresholds.get();
        int count = data.counter(name).add(now, t.windowMs());
        Severity sev = t.severity(count);
        if (sev == null) return null;
        return new Finding(sev, info + " (" + count + " in " + (t.windowMs() / 1000) + "s)");
    }
}
