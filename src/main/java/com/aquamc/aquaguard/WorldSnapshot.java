package com.aquamc.aquaguard;

import java.util.HashMap;
import java.util.Map;

/**
 * Block solidity around a player, copied on the main thread so Netty threads never touch Bukkit.
 * solid() returns null when the block was not sampled (unknown), never a guess.
 */
public final class WorldSnapshot {

    private final Map<Long, Boolean> solid = new HashMap<>();

    /** Packs x (26 bits), z (26 bits) and y+2048 (12 bits) into one key. Valid for |x|,|z| < 2^25 and -2048 <= y < 2048. */
    public static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) (y + 2048) & 0xFFFL);
    }

    public synchronized void put(int x, int y, int z, boolean isSolid) {
        solid.put(key(x, y, z), isSolid);
    }

    /** @return true/false if sampled, null if unknown. */
    public synchronized Boolean solid(int x, int y, int z) {
        return solid.get(key(x, y, z));
    }

    public synchronized int size() { return solid.size(); }
}
