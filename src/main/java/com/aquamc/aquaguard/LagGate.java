package com.aquamc.aquaguard;

/** Decides whether timing evidence is trustworthy right now (player connection + server health). */
public final class LagGate {

    private final AquaGuard plugin;
    private volatile double maxPing = 250, maxJitter = 100, minTps = 18.5, maxMspt = 40.0;
    private volatile double tps = 20.0, mspt = 0.0;

    public LagGate(AquaGuard plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        var c = plugin.getConfig();
        maxPing = c.getDouble("lag.max-ping", 250);
        maxJitter = c.getDouble("lag.max-jitter", 100);
        minTps = c.getDouble("lag.min-tps", 18.5);
        maxMspt = c.getDouble("lag.max-mspt", 40.0);
    }

    public void update(double tps, double mspt) {
        this.tps = tps;
        this.mspt = mspt;
    }

    public boolean serverHealthy() {
        return tps >= minTps && mspt <= maxMspt;
    }

    public boolean ok(PlayerData d) {
        if (d.pingSamples() < 2) return false; // not enough data yet to know the connection is stable
        return serverHealthy() && d.ping() <= maxPing && d.pingSpread() <= maxJitter;
    }

    public String describe() {
        return String.format("TPS %.1f (min %.1f), MSPT %.1f (max %.1f), max ping %.0f ms, max jitter %.0f ms",
                tps, minTps, mspt, maxMspt, maxPing, maxJitter);
    }
}
