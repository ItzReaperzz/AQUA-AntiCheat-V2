package com.aquamc.aquaguard;

/** Decides whether timing evidence is trustworthy right now (player connection and server health). */
public final class LagGate {

    public record Limits(double maxPing, double maxJitter, double minTps, double maxMspt) {
        public static Limits from(ConfigSource c) {
            return new Limits(
                    c.getDouble("lag.max-ping", 250),
                    c.getDouble("lag.max-jitter", 100),
                    c.getDouble("lag.min-tps", 18.5),
                    c.getDouble("lag.max-mspt", 40.0));
        }
    }

    private volatile Limits limits;
    private volatile double tps = 20.0;
    private volatile double mspt = 0.0;

    public LagGate(Limits limits) { this.limits = limits; }

    public void setLimits(Limits l) { this.limits = l; }

    public void updateServer(double tps, double mspt) {
        this.tps = tps;
        this.mspt = mspt;
    }

    public boolean serverHealthy() {
        Limits l = limits;
        return tps >= l.minTps() && mspt <= l.maxMspt();
    }

    /** Needs at least two ping samples so spread can be measured. */
    public boolean ok(PlayerData d) {
        if (d.pingSamples() < 2) return false;
        Limits l = limits;
        return serverHealthy() && d.ping() <= l.maxPing() && d.pingSpread() <= l.maxJitter();
    }

    public String describe() {
        Limits l = limits;
        return String.format("TPS %.1f (min %.1f), MSPT %.1f (max %.1f), max ping %.0f ms, max jitter %.0f ms",
                tps, l.minTps(), mspt, l.maxMspt(), l.maxPing(), l.maxJitter());
    }
}
