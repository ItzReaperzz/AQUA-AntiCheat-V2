package com.aquamc.aquaguard;

/**
 * A single detection. lagSuspect=true means the evidence was produced while the player's connection looked
 * unstable (ping or jitter). Such findings are still logged, but they never reach staff alerts and never
 * count toward the normal severity thresholds.
 */
public record Finding(Severity severity, String info, boolean lagSuspect) {
    public Finding(Severity severity, String info) { this(severity, info, false); }
}
