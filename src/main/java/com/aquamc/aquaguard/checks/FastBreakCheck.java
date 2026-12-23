package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Several block breaks completed in the SAME server tick, repeatedly. Vanilla allows at most one completed break
 * per tick, so a run of same-tick breaks is the evidence. A single pair is not, because it can come from bunching.
 * This is coarser than the old millisecond check: very fast single-tick breaks are not separable from jitter.
 */
public final class FastBreakCheck extends Check {
    public FastBreakCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("FastBreak", t, p); }

    @Override public boolean lagSensitive() { return true; }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        Fresh f = fresh(d, d.breaks, name());
        String runKey = name() + ":run";
        long r = d.cursor(runKey);
        if (r == Long.MIN_VALUE) r = 0;
        int need = (int) param("same-tick-run", 2);
        long prev = f.prev();
        boolean has = prev != Long.MIN_VALUE;
        List<Finding> out = new ArrayList<>();
        for (long t : f.times()) {
            if (has && t == prev) r++; else r = 0;
            prev = t;
            has = true;
            if (ok && r >= need) {
                Finding x = finding(d, "block breaks in one server tick, run of " + r, now);
                if (x != null) out.add(x);
                r = 0;
            }
        }
        d.setCursor(runKey, r);
        return out;
    }
}
