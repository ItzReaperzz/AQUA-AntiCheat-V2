package com.aquamc.aquaguard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Bounded log of events. Each event gets a sequence number, so a consumer can ask for "everything after the last
 * event I saw" by sequence, not by value. (Value-based cursors silently drop several events that share a value,
 * e.g. two breaks completed in the same server tick.)
 */
public final class EventLog {

    /** An event with its sequence number. */
    public record Seen(long seq, long value) { }

    private final ArrayDeque<Seen> entries = new ArrayDeque<>();
    private final int cap;
    private long nextSeq = 1;

    public EventLog(int cap) {
        if (cap < 1) throw new IllegalArgumentException("cap");
        this.cap = cap;
    }

    public synchronized void add(long value) {
        entries.addLast(new Seen(nextSeq++, value));
        while (entries.size() > cap) entries.pollFirst();
    }

    /** Events in (now - windowMs, now]. */
    public synchronized int countWithin(long now, long windowMs) {
        int n = 0;
        for (Seen e : entries) if (e.value() <= now && now - e.value() <= windowMs) n++;
        return n;
    }

    /** Values with from <= value <= to, oldest first. */
    public synchronized List<Long> between(long from, long to) {
        List<Long> out = new ArrayList<>();
        for (Seen e : entries) if (e.value() >= from && e.value() <= to) out.add(e.value());
        return out;
    }

    /** Events whose sequence number is greater than afterSeq (0 = all), oldest first. */
    public synchronized List<Seen> sinceSeq(long afterSeq) {
        List<Seen> out = new ArrayList<>();
        for (Seen e : entries) if (e.seq() > afterSeq) out.add(e);
        return out;
    }

    public synchronized int size() { return entries.size(); }

    public synchronized long last() { return entries.isEmpty() ? Long.MIN_VALUE : entries.peekLast().value(); }
}
