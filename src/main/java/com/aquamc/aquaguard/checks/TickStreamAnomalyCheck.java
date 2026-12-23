package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Validates a modern client's tick-marker stream against the SERVER clock, every window-ms (default 2 s).
 * Expected markers = 40 (20 per second). A window outside +-tolerance marks the stream unusable for tick checks,
 * and persistence-windows bad windows in a row raise a finding. This catches suppressed markers (count 0) and
 * timers (count too high), neither of which can be judged by the client itself.
 *
 * Blind spot: while the stream is unusable the tick-based checks do not run. The anomaly finding is the signal.
 */
public final class TickStreamAnomalyCheck extends Check {

    public TickStreamAnomalyCheck(Supplier<Thresholds> t, Supplier<Map<String, Double>> p) {
        super("TickStreamAnomaly", t, p);
    }

    @Override
    public List<Finding> onHeartbeat(PlayerData d, long now) {
        if (!d.modern) {
            d.setStreamOk(false);
            d.setStreamBad(0);
            return List.of();
        }
        long window = (long) param("window-ms", 2000);
        long last = d.streamLastEval();
        if (last == Long.MIN_VALUE) {
            d.setStreamLastEval(now);
            return List.of();
        }
        if (now - last < window) return List.of();

        double expected = param("expected-markers", 40);
        int count = d.tickEndsWithin(now, window);
        double ratio = count / expected;
        boolean bad = Math.abs(ratio - 1.0) > param("tolerance", 0.10);
        d.setStreamLastEval(now);
        d.setStreamOk(!bad);
        if (!bad) {
            d.setStreamBad(0);
            return List.of();
        }
        d.setStreamBad(d.streamBad() + 1);
        if (d.streamBad() < (int) param("persistence-windows", 3)) return List.of();

        Finding f = finding(d, String.format("client tick markers %d in %.0f s (%.0f%% of expected)",
                count, window / 1000.0, ratio * 100), now);
        return f == null ? List.of() : List.of(f);
    }
}
