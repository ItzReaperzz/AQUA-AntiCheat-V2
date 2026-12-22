package com.aquamc.aquaguard;

import java.util.ArrayDeque;

/** Knockback received from the server (velocity events). Used by AntiKB-style checks and LongJump allowances. */
public final class VelocityHistory {

    public record Sample(long at, double x, double y, double z) { }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    private final int cap;

    public VelocityHistory(int cap) {
        if (cap < 1) throw new IllegalArgumentException("cap");
        this.cap = cap;
    }

    public synchronized void add(long at, double x, double y, double z) {
        samples.addLast(new Sample(at, x, y, z));
        while (samples.size() > cap) samples.pollFirst();
    }

    public synchronized int countWithin(long now, long windowMs) {
        int n = 0;
        for (Sample s : samples) if (s.at() <= now && now - s.at() <= windowMs) n++;
        return n;
    }

    public synchronized Sample newest() { return samples.peekLast(); }
}
