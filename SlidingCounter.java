package com.aquamc.aquaguard;

import java.util.ArrayDeque;

public final class SlidingCounter {

    private final ArrayDeque<Long> times = new ArrayDeque<>();

    /** Records an event and returns how many events happened in the last windowMs. */
    public synchronized int add(long now, long windowMs) {
        times.addLast(now);
        while (!times.isEmpty() && now - times.peekFirst() > windowMs) times.pollFirst();
        return times.size();
    }
}
