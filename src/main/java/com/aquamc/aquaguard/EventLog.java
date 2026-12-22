package com.aquamc.aquaguard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Bounded list of event timestamps (ms). */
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

    /** Events in (now - windowMs, now]. */
    public synchronized int countWithin(long now, long windowMs) {
        int n = 0;
        for (long t : times) if (t <= now && now - t <= windowMs) n++;
        return n;
    }

    /** Events with from <= t <= to, oldest first. */
    public synchronized List<Long> between(long from, long to) {
        List<Long> out = new ArrayList<>();
        for (long t : times) if (t >= from && t <= to) out.add(t);
        return out;
    }

    /** Events strictly after 'after' (Long.MIN_VALUE = all), oldest first. */
    public synchronized List<Long> since(long after) {
        List<Long> out = new ArrayList<>();
        for (long t : times) if (t > after) out.add(t);
        return out;
    }

    public synchronized int size() { return times.size(); }

    public synchronized long last() { return times.isEmpty() ? Long.MIN_VALUE : times.peekLast(); }
}
