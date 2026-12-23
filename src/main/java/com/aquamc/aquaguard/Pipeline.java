package com.aquamc.aquaguard;

/**
 * Single entry point for packet and event data. Live server and replay harness use the same methods.
 * Times for Bukkit-originated events are SERVER TICKS (exact, main-thread); packet times are milliseconds.
 * Callers must hold the PlayerData monitor.
 */
public final class Pipeline {

    private final CheckManager checks;
    private final FindingSink sink;

    public Pipeline(CheckManager checks, FindingSink sink) {
        this.checks = checks;
        this.sink = sink;
    }

    /**
     * Tick-based checks run only when: not bypassed, the client's tick stream is currently in range
     * (TickStreamAnomaly), and the server itself is healthy. Client ping is deliberately NOT part of this.
     */
    public static boolean ok(PlayerData d, LagGate gate) {
        return !d.bypass && d.tickTrusted() && gate.serverHealthy();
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

    public void packet(PlayerData d, long now) { d.packets.add(now); }

    public void invalid(PlayerData d, String reason) { d.addInvalid(reason); }

    public void place(PlayerData d, long serverTick) { d.placements.add(serverTick); }

    public void breakBlock(PlayerData d, long serverTick) { d.breaks.add(serverTick); }

    public void containerOpen(PlayerData d, long nowMs, long serverTick) { d.openContainer(nowMs, serverTick); }

    public void containerClose(PlayerData d, long nowMs) { d.closeContainer(nowMs); }

    public void containerClick(PlayerData d, long serverTick) { d.containerClicks.add(serverTick); }

    public void tickEnd(PlayerData d, long now, LagGate gate) {
        d.setLagSuspect(!gate.pingOk(d));
        TickContext ctx = d.endTick(now);
        checks.run(d, ctx, now, ok(d, gate), sink);
    }

    /** Server-clock heartbeat (every 100 ms). Drives the client tick-stream health check. */
    public void heartbeat(PlayerData d, long now, LagGate gate) {
        d.setLagSuspect(!gate.pingOk(d));
        checks.heartbeat(d, now, sink);
    }

    public void launch(PlayerData d, long nowMs, long serverTick, String itemType) {
        d.launchLogs.computeIfAbsent(itemType, k -> new EventLog(64)).add(serverTick);
        checks.onLaunch(d, nowMs, sink);
    }
}
