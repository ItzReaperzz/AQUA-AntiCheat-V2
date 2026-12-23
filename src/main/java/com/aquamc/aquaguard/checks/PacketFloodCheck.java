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

/** More packets per second than any honest client sends. Lag bursts are NOT judged (ok must be true). */
public final class PacketFloodCheck extends Check {
    public PacketFloodCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) { super("PacketFlood", t, p); }

    @Override public boolean lagSensitive() { return true; }

    @Override
    public List<Finding> evaluate(PlayerData d, TickContext ctx, long now, boolean ok) {
        if (!ok) return List.of();
        long last = d.cursor(name());
        if (last != Long.MIN_VALUE && now - last < 1000) return List.of(); // at most one flag per second
        int n = d.packets.countWithin(now, 1000);
        if (n <= param("max-packets-per-second", 150)) return List.of();
        d.setCursor(name(), now);
        Finding f = finding(d, n + " packets in 1 s", now);
        return f == null ? List.of() : List.of(f);
    }
}
