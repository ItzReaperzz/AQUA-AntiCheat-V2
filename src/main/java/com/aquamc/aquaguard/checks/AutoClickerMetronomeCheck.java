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

/**
 * Click gaps measured in client ticks (immune to ping). Flags when almost every gap in a block of clicks is the
 * same length. Counts attack packets (entity hits) only, so mining swings are excluded. Air-click macros are not covered.
 */
public final class AutoClickerMetronomeCheck extends Check {
    public AutoClickerMetronomeCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("AutoClickerMetronome", t, p); }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        if (!ok) return List.of();
        int need = (int) param("sample-gaps", 80);
        double agree = param("min-agreement", 0.97);
        List<Integer> ticks = d.attackTickList();
        if (ticks.size() < need + 1) return List.of();
        List<Integer> recent = ticks.subList(ticks.size() - need - 1, ticks.size());
        Map<Integer, Integer> counts = new HashMap<>();
        for (int i = 1; i < recent.size(); i++) counts.merge(recent.get(i) - recent.get(i - 1), 1, Integer::sum);
        int bestGap = -1, bestCount = 0;
        for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
            if (e.getValue() > bestCount) { bestCount = e.getValue(); bestGap = e.getKey(); }
        }
        d.clearAttackTicks();
        double frac = bestCount / (double) need;
        if (frac < agree) return List.of();
        Finding f = finding(d, String.format("%.0f%% of %d attack gaps are exactly %d ticks", frac * 100, need, bestGap), now);
        return f == null ? List.of() : List.of(f);
    }
}
