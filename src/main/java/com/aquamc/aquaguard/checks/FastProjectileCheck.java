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

/** Same item type thrown again sooner than its cooldown. Each item type is judged separately. Lag-gated. */
public final class FastProjectileCheck extends Check {
    public FastProjectileCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("FastProjectile", t, p); }

    @Override public boolean lagSensitive() { return true; }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        List<Finding> out = new ArrayList<>();
        long min = msToTicks(param("min-gap-ms", 800));
        for (Map.Entry<String, EventLog> e : new ArrayList<>(d.launchLogs.entrySet())) {
            Fresh f = fresh(d, e.getValue(), name() + ":" + e.getKey());
            if (!ok) continue;
            for (long gap : gapsBelowTicks(f, min)) {
                Finding x = finding(d, e.getKey() + " thrown " + gap + " tick(s) after the previous one", now);
                if (x != null) out.add(x);
            }
        }
        return out;
    }
}
