package com.aquamc.aquaguard;

import java.util.ArrayDeque;

/** Bounded list of event timestamps. Counts events inside a time window. */
public final class EventLog {

    private final ArrayDeque<Long> times = new ArrayDeque<>();
    private final int cap;

    public EventLog(int cap) {
        if (cap < 1) throw new IllegalArgumentException("cap");
        this.cap = cap;
    }

    public synchronized void add(long at) {
        times.addLast(at);
        while (times.size() > cap) times.pollFirst();
    }

    /** Events with timestamp in (now - windowMs, now]. */
    public synchronized int countWithin(long now, long windowMs) {
        int n = 0;
        for (long t : times) if (t <= now && now - t <= windowMs) n++;
        return n;
    }

    public synchronized int size() { return times.size(); }

    public synchronized long last() { return times.isEmpty() ? Long.MIN_VALUE : times.peekLast(); }
}
