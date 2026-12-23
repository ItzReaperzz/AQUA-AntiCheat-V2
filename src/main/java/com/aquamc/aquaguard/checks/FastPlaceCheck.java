package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Action;
import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Block placements closer together than the vanilla placement delay, measured in SERVER TICKS.
 * Gaps of 0 ticks (bunching) are ignored. The threshold is rounded up, so a 3-tick threshold flags only
 * 1-2 tick gaps. That leaves a 1-tick margin against server jitter at the vanilla 4-tick delay (verify for 1.21.11).
 */
public final class FastPlaceCheck extends Check {
    public FastPlaceCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("FastPlace", t, p); }

    @Override public boolean lagSensitive() { return true; }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        Fresh f = fresh(d, d.placements, name());
        if (!ok) return List.of();
        List<Finding> out = new ArrayList<>();
        for (long gap : gapsBelowTicks(f, msToTicks(param("min-gap-ms", 150)))) {
            Finding x = finding(d, "block placed " + gap + " tick(s) after the previous one", now);
            if (x != null) out.add(x);
        }
        return out;
    }
}
