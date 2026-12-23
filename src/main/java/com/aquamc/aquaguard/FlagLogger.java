package com.aquamc.aquaguard;

import java.io.File;

/**
 * Appends findings to plugins/AquaGuard/flags.log through a BOUNDED queue (flags-log.queue-capacity).
 * When the queue is full, lines are dropped and counted instead of growing memory. Rotation and batched writes
 * live in FlagFileSink and AsyncLog, which are unit-tested. Not compiled in this sandbox (plugin glue).
 */
public final class FlagLogger {

    private final AsyncLog log;

    public FlagLogger(AquaGuard plugin) {
        var cfg = plugin.getConfig();
        long maxBytes = cfg.getLong("flags-log.max-mb", 5) * 1024L * 1024L;
        int keep = Math.max(1, cfg.getInt("flags-log.keep", 3));
        int capacity = Math.max(100, cfg.getInt("flags-log.queue-capacity", 10000));
        File dir = plugin.getDataFolder();
        this.log = new AsyncLog(new FlagFileSink(dir, "flags.log", maxBytes, keep), capacity,
                err -> plugin.getLogger().warning("flags.log write failed: " + err));
        log.start();
    }

    public void log(String line) { log.offer(line); }

    /** Lines dropped because the queue was full. */
    public long dropped() { return log.dropped(); }

    public void close() { log.stop(); }
}
