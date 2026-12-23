package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Many quick clicks in the first moments after a container opens, measured in SERVER TICKS.
 * Zero-tick gaps (bunching) are ignored. One finding per container session.
 */
public final class ChestStealerCheck extends Check {
    public ChestStealerCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("ChestStealer", t, p); }

    @Override public boolean lagSensitive() { return true; }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        long opened = d.containerOpenedTick();
        if (!ok || opened < 0 || d.cursor(name()) == opened) return List.of();
        long windowTicks = msToTicks(param("window-ms", 2000));
        long minTicks = msToTicks(param("min-gap-ms", 80));
        List<Long> clicks = d.containerClicks.between(opened, opened + windowTicks);
        int fast = 0;
        for (int i = 1; i < clicks.size(); i++) {
            long gap = clicks.get(i) - clicks.get(i - 1);
            if (gap > 0 && gap < minTicks) fast++;
        }
        if (fast < (int) param("min-fast-gaps", 4)) return List.of();
        d.setCursor(name(), opened);
        Finding f = finding(d, fast + " quick click gaps (under " + minTicks + " tick) in the first "
                + (windowTicks * 50 / 1000.0) + " s after opening", now);
        return f == null ? List.of() : List.of(f);
    }
}
