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

/** Bow released before the minimum draw time. Lag-gated. Weak short shots are legitimate: EXPERIMENTAL. */
public final class FastBowCheck extends Check {
    public FastBowCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("FastBow", t, p); }

    @Override public boolean lagSensitive() { return true; }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        List<Finding> out = new ArrayList<>();
        for (Action a : ctx.actions()) {
            if (a.type() != Action.Type.RELEASE) continue;
            long use = d.takeLastUse();
            if (!ok || use < 0 || !"BOW".equals(d.held(d.currentSlot()))) continue;
            long draw = a.at() - use;
            if (draw < 0 || draw >= (long) param("min-draw-ms", 900)) continue;
            Finding x = finding(d, "bow released after " + draw + " ms of draw", now);
            if (x != null) out.add(x);
        }
        return out;
    }
}
