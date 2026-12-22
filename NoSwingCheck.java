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

/** Attack packets in a client tick that has no arm swing (vanilla sends swing before attack in the same tick). */
public final class NoSwingCheck extends Check {
    public NoSwingCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("NoSwing", t, p); }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        if (!ok) return List.of();
        boolean attack = false, swing = false;
        for (Action a : ctx.actions()) {
            if (a.type() == Action.Type.ATTACK) attack = true;
            if (a.type() == Action.Type.SWING) swing = true;
        }
        if (!attack || swing) return List.of();
        Finding f = finding(d, "attack packet without an arm swing in the same tick", now);
        return f == null ? List.of() : List.of(f);
    }
}
