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

/** Packet fields no vanilla client can send (non-finite coordinates, pitch beyond +-90). Deterministic: ignores lag. */
public final class InvalidPacketsCheck extends Check {
    public InvalidPacketsCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("InvalidPackets", t, p); }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        List<Finding> out = new ArrayList<>();
        for (String reason : d.drainInvalid()) {
            Finding f = finding(d, reason, now);
            if (f != null) out.add(f);
        }
        return out;
    }
}
