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

/** Block placements closer together than the vanilla placement delay. Lag-gated: bursts are not judged. */
public final class FastPlaceCheck extends Check {
    public FastPlaceCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("FastPlace", t, p); }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        Fresh f = fresh(d, d.placements, name());
        if (!ok) return List.of();
        List<Finding> out = new ArrayList<>();
        for (long gap : gapsBelow(f, (long) param("min-gap-ms", 150))) {
            Finding x = finding(d, "block placed " + gap + " ms after the previous one", now);
            if (x != null) out.add(x);
        }
        return out;
    }
}
