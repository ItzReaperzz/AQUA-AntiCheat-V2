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

/** Clicks per 6-second window (client ticks) above a sustained human-possible rate. Counts entity attacks only; mining swings excluded. EXPERIMENTAL. */
public final class AutoClickerSustainedCheck extends Check {
    public AutoClickerSustainedCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("AutoClickerSustained", t, p); }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        if (!ok) return List.of();
        int window = (int) param("window-ticks", 120);
        int max = (int) param("max-clicks-window", 96);
        List<Integer> per = d.attacksPerTickList();
        if (per.size() < window) return List.of();
        int sum = 0;
        for (int i = per.size() - window; i < per.size(); i++) sum += per.get(i);
        if (sum < max) return List.of();
        d.clearAttacksPerTick();
        Finding f = finding(d, String.format("%d clicks in %.1f s", sum, window * 0.05), now);
        return f == null ? List.of() : List.of(f);
    }
}
