package com.aquamc.aquaguard;

import java.util.ArrayDeque;
import java.util.Iterator;

/** Recent position updates, newest last. Feeds the movement engine (Phase 3). */
public final class MovementHistory {

    public record Sample(long at, double x, double y, double z, boolean onGround) { }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    private final int cap;

    public MovementHistory(int cap) {
        if (cap < 1) throw new IllegalArgumentException("cap");
        this.cap = cap;
    }

    public synchronized void add(Sample s) {
        samples.addLast(s);
        while (samples.size() > cap) samples.pollFirst();
    }

    /** @param age 0 = newest; returns null when there is no sample that old. */
    public synchronized Sample ago(int age) {
        if (age < 0 || age >= samples.size()) return null;
        Iterator<Sample> it = samples.descendingIterator();
        Sample s = null;
        for (int i = 0; i <= age; i++) s = it.next();
        return s;
    }

    public synchronized int size() { return samples.size(); }
}
