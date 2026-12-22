package com.aquamc.aquaguard;

/**
 * The single entry point for packet and event data. The plugin's packet listener, Bukkit listeners and the
 * replay harness all call these methods, so tests exercise the same path as production.
 * Callers must hold the PlayerData monitor.
 */
public final class Pipeline {

    private final CheckManager checks;
    private final FindingSink sink;

    public Pipeline(CheckManager checks, FindingSink sink) {
        this.checks = checks;
        this.sink = sink;
    }

    /** Timing evidence is trusted only for unbypassed modern clients on a stable connection and server. */
    public static boolean ok(PlayerData d, LagGate gate) {
        return !d.bypass && d.tickTrusted() && gate.ok(d);
    }

    public void action(PlayerData d, Action a) { d.record(a); }

    public void use(PlayerData d, long now, int slot) {
        d.noteThrowUse(now);
        d.record(new Action(Action.Type.USE_ITEM, slot, now));
    }

    public void move(PlayerData d, long now, boolean hasPos, double x, double y, double z, boolean onGround) {
        d.onMove(now, hasPos, x, y, z, onGround);
    }

    public void tickEnd(PlayerData d, long now, LagGate gate) {
        TickContext ctx = d.endTick(now);
        checks.run(d, ctx, now, ok(d, gate), sink);
    }

    public void launch(PlayerData d, long now) {
        checks.onLaunch(d, now, sink);
    }
}
