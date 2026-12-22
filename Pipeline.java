package com.aquamc.aquaguard;

/**
 * The single entry point for packet and event data. Packet listeners, Bukkit listeners and the replay harness
 * all call these methods, so tests exercise the same path as production. Callers must hold the PlayerData monitor.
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
        d.setLastUse(now);
    }

    public void release(PlayerData d, long now) {
        d.record(new Action(Action.Type.RELEASE, -1, now));
    }

    public void move(PlayerData d, long now, boolean hasPos, double x, double y, double z, boolean onGround) {
        d.onMove(now, hasPos, x, y, z, onGround);
    }

    /** Every received play packet (for flood detection). */
    public void packet(PlayerData d, long now) { d.packets.add(now); }

    /** A packet field the protocol cannot produce (e.g. NaN coordinate). */
    public void invalid(PlayerData d, String reason) { d.addInvalid(reason); }

    public void place(PlayerData d, long now) { d.placements.add(now); }

    public void breakBlock(PlayerData d, long now) { d.breaks.add(now); }

    public void containerOpen(PlayerData d, long now) { d.openContainer(now); }

    public void containerClose(PlayerData d, long now) { d.closeContainer(now); }

    public void containerClick(PlayerData d, long now) { d.containerClicks.add(now); }

    public void tickEnd(PlayerData d, long now, LagGate gate) {
        TickContext ctx = d.endTick(now);
        checks.run(d, ctx, now, ok(d, gate), sink);
    }

    public void launch(PlayerData d, long now, String itemType) {
        d.launchLogs.computeIfAbsent(itemType, k -> new EventLog(64)).add(now);
        checks.onLaunch(d, now, sink);
    }

    public void launch(PlayerData d, long now) { launch(d, now, "ENDER_PEARL"); }
}
