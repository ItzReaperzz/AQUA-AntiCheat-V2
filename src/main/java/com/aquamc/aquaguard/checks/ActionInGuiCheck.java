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

/** Attacks or item use while a container screen is open (vanilla does not allow it). Lag-gated; grace period covers open-packet delay. */
public final class ActionInGuiCheck extends Check {
    public ActionInGuiCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("ActionInGui", t, p); }

    @Override public boolean lagSensitive() { return true; }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        if (!ok || !d.isContainerOpen()) return List.of();
        if (now - d.containerOpenedAt() < (long) param("grace-ms", 250)) return List.of();
        boolean acted = false;
        for (Action a : ctx.actions()) {
            if (a.type() == Action.Type.ATTACK || a.type() == Action.Type.USE_ITEM) acted = true;
        }
        if (!acted) return List.of();
        Finding f = finding(d, "attack or item use while a container is open", now);
        return f == null ? List.of() : List.of(f);
    }
}
