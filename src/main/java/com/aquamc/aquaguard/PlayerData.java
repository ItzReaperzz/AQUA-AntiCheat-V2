package com.aquamc.aquaguard;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Per-player state. Callers must hold the PlayerData monitor around pipeline calls and sampler writes.
 * Two clocks are used: client tick markers (client-side, counted by tickEnds) and server ticks (exact,
 * used for Bukkit-originated events). The client tick stream is validated against the server clock.
 */
public final class PlayerData {

    /** A use-item packet (pearl / wind charge candidate), evaluated at the end of its tick. */
    public static final class ThrowUse {
        public final long at;
        public boolean evaluated, throwable, swung, valid, counted;
        public String item = "";
        ThrowUse(long at) { this.at = at; }
    }

    private static final String ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int ATTACK_TICK_CAP = 200;
    private static final int ATTACKS_PER_TICK_CAP = 400;
    private static final int INVALID_CAP = 100;
    private static final long TICK_WINDOW_MS = 2000;

    private final UUID uuid;
    private final String name;

    // violations
    private final Map<String, Integer> violations = new ConcurrentHashMap<>();
    private final Map<String, Long> lastFlag = new ConcurrentHashMap<>();
    private final Map<String, SlidingCounter> counters = new ConcurrentHashMap<>();
    public final Map<String, long[]> lastAlert = new ConcurrentHashMap<>();

    // client tick tracking
    private final List<Action> pending = new ArrayList<>();
    private final ArrayDeque<Long> tickEnds = new ArrayDeque<>();
    private int currentSlot, slotAtTickStart;
    private boolean slotKnown;
    private double lastY, fallDistance, peakFall;
    private boolean haveY;
    private int tickIndex, attacksThisTick;
    private final ArrayDeque<Integer> attackTicks = new ArrayDeque<>();
    private final ArrayDeque<Integer> attacksPerTick = new ArrayDeque<>();

    // client tick stream health (set by TickStreamAnomalyCheck on the server heartbeat)
    private long streamLastEval = Long.MIN_VALUE;
    private boolean streamOk;
    private int streamBad;

    // per-check cursors and small state values
    private final Map<String, Long> cursors = new HashMap<>();
    private final List<String> invalid = new ArrayList<>();

    // use / release and container session state
    private long lastUseAt = -1;
    private boolean containerOpen;
    private long containerOpenedAt = -1, containerClosedAt = -1, containerOpenedTick = -1;

    // written by the sampler / packet handler
    public volatile boolean modern;
    public volatile boolean bypass;
    private volatile boolean lagSuspect;
    public volatile String[] hotbar = new String[9];
    private final ArrayDeque<Integer> pings = new ArrayDeque<>();

    // throw tracking
    public final Object throwLock = new Object();
    public final ArrayDeque<ThrowUse> uses = new ArrayDeque<>();
    public final ArrayDeque<Long> launches = new ArrayDeque<>();

    // case grouping
    private String caseId;
    private long caseLastAt;
    private int caseFindings;

    // logs (Bukkit-originated logs hold SERVER TICKS; packet logs hold milliseconds)
    public final MovementHistory movement = new MovementHistory(40);
    public final VelocityHistory knockback = new VelocityHistory(16);
    public final EventLog placements = new EventLog(64);
    public final EventLog breaks = new EventLog(64);
    public final EventLog containerOpens = new EventLog(16);
    public final EventLog containerClicks = new EventLog(128);
    public final EventLog totemPops = new EventLog(16);
    public final EventLog packets = new EventLog(600);
    public final Map<String, EventLog> launchLogs = new ConcurrentHashMap<>();

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    public UUID uuid() { return uuid; }
    public String name() { return name; }

    // ---------------- violations ----------------

    public int vl(String check) { return violations.getOrDefault(check, 0); }

    public int addVl(String check) {
        lastFlag.put(check, System.currentTimeMillis());
        return violations.merge(check, 1, Integer::sum);
    }

    public SlidingCounter counter(String check) {
        return counters.computeIfAbsent(check, k -> new SlidingCounter());
    }

    public void decay(long now, long decayMillis) {
        for (Map.Entry<String, Integer> e : violations.entrySet()) {
            long last = lastFlag.getOrDefault(e.getKey(), 0L);
            if (e.getValue() > 0 && now - last >= decayMillis) {
                violations.put(e.getKey(), e.getValue() - 1);
                lastFlag.put(e.getKey(), now);
            }
        }
    }

    // ---------------- cases ----------------

    public synchronized String touchCase(long now) {
        if (caseId == null || now - caseLastAt > 600_000L) {
            StringBuilder sb = new StringBuilder("AG-");
            ZonedDateTime t = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneOffset.UTC);
            sb.append(String.format("%02d%02d-", t.getMonthValue(), t.getDayOfMonth()));
            ThreadLocalRandom r = ThreadLocalRandom.current();
            for (int i = 0; i < 4; i++) sb.append(ID_CHARS.charAt(r.nextInt(ID_CHARS.length())));
            caseId = sb.toString();
            caseFindings = 0;
        }
        caseLastAt = now;
        caseFindings++;
        return caseId;
    }

    public synchronized int caseFindings() { return caseFindings; }

    // ---------------- lag flag ----------------

    public boolean lagSuspect() { return lagSuspect; }
    public void setLagSuspect(boolean v) { lagSuspect = v; }

    // ---------------- client ticks ----------------

    public void syncSlot(int slot) {
        if (!slotKnown) {
            slotKnown = true;
            currentSlot = slot;
            slotAtTickStart = slot;
        }
    }

    public void record(Action a) {
        pending.add(a);
        if (a.type() == Action.Type.SLOT) {
            currentSlot = a.slot();
        } else if (a.type() == Action.Type.ATTACK) {
            attackTicks.addLast(tickIndex);
            while (attackTicks.size() > ATTACK_TICK_CAP) attackTicks.pollFirst();
            attacksThisTick++;
        }
    }

    public int currentSlot() { return currentSlot; }

    /** Called for each client tick-end marker: returns the actions of the tick that just ended. */
    public TickContext endTick(long now) {
        TickContext ctx = new TickContext(List.copyOf(pending), slotAtTickStart, peakFall, hotbar);
        pending.clear();
        slotAtTickStart = currentSlot;
        peakFall = fallDistance;
        attacksPerTick.addLast(attacksThisTick);
        while (attacksPerTick.size() > ATTACKS_PER_TICK_CAP) attacksPerTick.pollFirst();
        attacksThisTick = 0;
        tickIndex++;
        tickEnds.addLast(now);
        while (!tickEnds.isEmpty() && now - tickEnds.peekFirst() > TICK_WINDOW_MS) tickEnds.pollFirst();
        return ctx;
    }

    /** Client tick markers with timestamp in (now - windowMs, now]. */
    public int tickEndsWithin(long now, long windowMs) {
        int n = 0;
        for (long t : tickEnds) if (t <= now && now - t < windowMs) n++;
        return n;
    }

    /**
     * Tick-based checks may run only for a modern client whose tick stream the server-side heartbeat
     * currently considers in range. Before the first good window (about 2 s after the first heartbeat), this is false.
     */
    public boolean tickTrusted() {
        return modern && streamOk;
    }

    public long streamLastEval() { return streamLastEval; }
    public void setStreamLastEval(long at) { streamLastEval = at; }
    public boolean streamOk() { return streamOk; }
    public void setStreamOk(boolean v) { streamOk = v; }
    public int streamBad() { return streamBad; }
    public void setStreamBad(int n) { streamBad = n; }

    /** Position update. Fall distance accumulates while airborne and resets on the ground. */
    public void onMove(long now, boolean hasPosition, double x, double y, double z, boolean onGround) {
        if (hasPosition) {
            movement.add(new MovementHistory.Sample(now, x, y, z, onGround));
            if (haveY && !onGround) fallDistance = Math.max(0, fallDistance + (lastY - y));
            lastY = y;
            haveY = true;
        }
        if (onGround) fallDistance = 0;
        if (fallDistance > peakFall) peakFall = fallDistance;
    }

    // ---------------- attack-based clicker state (mining swings are NOT counted) ----------------

    public List<Integer> attackTickList() { return new ArrayList<>(attackTicks); }
    public void clearAttackTicks() { attackTicks.clear(); }
    public List<Integer> attacksPerTickList() { return new ArrayList<>(attacksPerTick); }
    public void clearAttacksPerTick() { attacksPerTick.clear(); }

    // ---------------- cursors and small state ----------------

    /** Last timestamp evaluated by a check, or Long.MIN_VALUE if none. */
    public long cursor(String key) { return cursors.getOrDefault(key, Long.MIN_VALUE); }
    public void setCursor(String key, long at) { cursors.put(key, at); }

    public void addInvalid(String reason) {
        if (invalid.size() < INVALID_CAP) invalid.add(reason);
    }

    public List<String> drainInvalid() {
        List<String> out = new ArrayList<>(invalid);
        invalid.clear();
        return out;
    }

    public void setLastUse(long at) { lastUseAt = at; }

    /** Returns the time of the last item use and forgets it (-1 if none). */
    public long takeLastUse() {
        long v = lastUseAt;
        lastUseAt = -1;
        return v;
    }

    /** Material name in a hotbar slot, or "" if unknown or empty. */
    public String held(int slot) {
        return slot >= 0 && slot < hotbar.length && hotbar[slot] != null ? hotbar[slot] : "";
    }

    public void openContainer(long nowMs, long serverTick) {
        containerOpen = true;
        containerOpenedAt = nowMs;
        containerOpenedTick = serverTick;
        containerOpens.add(serverTick);
    }

    public void closeContainer(long nowMs) {
        containerOpen = false;
        containerClosedAt = nowMs;
    }

    public boolean isContainerOpen() { return containerOpen; }
    public long containerOpenedAt() { return containerOpenedAt; }
    public long containerClosedAt() { return containerClosedAt; }
    /** Server tick of the last container open, or -1 if none. */
    public long containerOpenedTick() { return containerOpenedTick; }

    // ---------------- ping ----------------

    public void addPing(int ping) {
        synchronized (pings) {
            pings.addLast(ping);
            while (pings.size() > 4) pings.pollFirst();
        }
    }

    public int pingSamples() { synchronized (pings) { return pings.size(); } }

    public int ping() { synchronized (pings) { return pings.isEmpty() ? 0 : pings.peekLast(); } }

    public int pingSpread() {
        synchronized (pings) {
            if (pings.isEmpty()) return 0;
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int p : pings) { lo = Math.min(lo, p); hi = Math.max(hi, p); }
            return hi - lo;
        }
    }

    // ---------------- throws ----------------

    public void noteThrowUse(long at) {
        synchronized (throwLock) {
            uses.addLast(new ThrowUse(at));
            while (uses.size() > 64) uses.pollFirst();
        }
    }

    public void evaluateUse(long at, boolean throwable, boolean swung, boolean valid, String item) {
        synchronized (throwLock) {
            for (Iterator<ThrowUse> it = uses.descendingIterator(); it.hasNext(); ) {
                ThrowUse u = it.next();
                if (u.at == at) {
                    u.evaluated = true;
                    u.throwable = throwable;
                    u.swung = swung;
                    u.valid = valid;
                    u.item = item;
                    return;
                }
            }
        }
    }
}
