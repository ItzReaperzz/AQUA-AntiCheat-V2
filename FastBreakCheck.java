package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Action;
import com.aquamc.aquaguard.EventLog;
import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Blocks finished breaking closer together than one client tick allows. Lag-gated. */
public final class FastBreakCheck extends Check {
    public FastBreakCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("FastBreak", t, p); }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        Fresh f = fresh(d, d.breaks, name());
        if (!ok) return List.of();
        List<Finding> out = new ArrayList<>();
        for (long gap : gapsBelow(f, (long) param("min-gap-ms", 40))) {
            Finding x = finding(d, "block broken " + gap + " ms after the previous one", now);
            if (x != null) out.add(x);
        }
        return out;
    }
}
