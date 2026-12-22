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

/** Many fast clicks in the first moments after a container opens (quick-move stealing). One finding per session. */
public final class ChestStealerCheck extends Check {
    public ChestStealerCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("ChestStealer", t, p); }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        long opened = d.containerOpenedAt();
        if (!ok || opened < 0 || d.cursor(name()) == opened) return List.of();
        long window = (long) param("window-ms", 2000);
        long min = (long) param("min-gap-ms", 80);
        List<Long> clicks = d.containerClicks.between(opened, opened + window);
        int fast = 0;
        for (int i = 1; i < clicks.size(); i++) if (clicks.get(i) - clicks.get(i - 1) < min) fast++;
        if (fast < (int) param("min-fast-gaps", 4)) return List.of();
        d.setCursor(name(), opened);
        Finding f = finding(d, fast + " click gaps under " + min + " ms in " + (window / 1000.0) + " s after opening", now);
        return f == null ? List.of() : List.of(f);
    }
}
