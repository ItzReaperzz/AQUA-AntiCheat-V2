package com.aquamc.aquaguard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Per-player state. Packet handling runs on Netty threads; samplers and Bukkit events run on the main thread. */
public final class PlayerData {

    /** A use-item packet (pearl / wind charge candidates), evaluated at the end of its tick. */
    public static final class ThrowUse {
        public final long at;
        public boolean evaluated, throwable, swung, valid, counted;
        public String item = "";
        ThrowUse(long at) { this.at = at; }
    }

    private static final String ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final UUID uuid;
    private final String name;

    // violations
    private final Map<String, Integer> violations = new ConcurrentHashMap<>();
    private final Map<String, Long> lastFlag = new ConcurrentHashMap<>();
    private final Map<String, SlidingCounter> counters = new ConcurrentHashMap<>();
    /** check -> {time of last alert, severity ordinal of last alert} */
    public final Map<String, long[]> lastAlert = new ConcurrentHashMap<>();

    // client tick tracking (Netty thread)
    private final List<Action> pending = new ArrayList<>();
    private final ArrayDeque<Long> tickEnds = new ArrayDeque<>();
    private int currentSlot, slotAtTickStart;
    private boolean slotKnown;
    private double lastY, fallDistance, peakFall;
    private boolean haveY;

    // written by the main-thread sampler, read by Netty threads
    public volatile boolean modern;
    public volatile boolean bypass;
    public volatile String[] hotbar = new String[9];
    private final ArrayDeque<Integer> pings = new ArrayDeque<>();

    // throw tracking (shared between threads, guarded by throwLock)
    public final Object throwLock = new Object();
    public final ArrayDeque<ThrowUse> uses = new ArrayDeque<>();
    public final ArrayDeque<Long> launches = new ArrayDeque<>();

    // case grouping
    private String caseId;
    private long caseLastAt;
    private int caseFindings;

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

    /** Findings for one player within 10 minutes of each other share a case id. */
    public synchronized String touchCase(long now) {
        if (caseId == null || now - caseLastAt > 600_000L) {
            StringBuilder sb = new StringBuilder("AG-");
            java.time.ZonedDateTime t = java.time.ZonedDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(now), java.time.ZoneOffset.UTC);
            sb.append(String.format("%02d%02d-", t.getMonthValue(), t.getDayOfMonth()));
            java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
            for (int i = 0; i < 4; i++) sb.append(ID_CHARS.charAt(r.nextInt(ID_CHARS.length())));
            caseId = sb.toString();
            caseFindings = 0;
        }
        caseLastAt = now;
        caseFindings++;
        return caseId;
    }

    public synchronized int caseFindings() { return caseFindings; }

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
        if (a.type() == Action.Type.SLOT) currentSlot = a.slot();
    }

    public int currentSlot() { return currentSlot; }

    /** Called for each client tick-end marker: returns the actions of the tick that just ended. */
    public TickContext endTick(long now) {
        TickContext ctx = new TickContext(List.copyOf(pending), slotAtTickStart, peakFall, hotbar);
        pending.clear();
        slotAtTickStart = currentSlot;
        peakFall = fallDistance;
        tickEnds.addLast(now);
        while (!tickEnds.isEmpty() && now - tickEnds.peekFirst() > 2000) tickEnds.pollFirst();
        return ctx;
    }

    /** True for a modern client whose tick markers arrive at roughly 20/s. Checks must not run otherwise. */
    public boolean tickTrusted() {
        return modern && tickEnds.size() >= 30 && tickEnds.size() <= 50;
    }

    public void onMove(boolean hasPosition, double y, boolean onGround) {
        if (hasPosition) {
            if (haveY && !onGround) fallDistance = Math.max(0, fallDistance + (lastY - y));
            lastY = y;
            haveY = true;
        }
        if (onGround) fallDistance = 0;
        if (fallDistance > peakFall) peakFall = fallDistance;
    }

    // ---------------- ping ----------------

    public void addPing(int ping) {
        synchronized (pings) {
            pings.addLast(ping);
            while (pings.size() > 4) pings.pollFirst();
        }
    }

    public int pingSamples() { synchronized (pings) { return pings.size(); } }

    public int ping() { synchronized (pings) { return pings.isEmpty() ? 0 : pings.peekLast(); } }

    /** Highest minus lowest of the last ~2 seconds of ping samples. */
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
