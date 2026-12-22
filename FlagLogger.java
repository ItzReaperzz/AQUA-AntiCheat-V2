package com.aquamc.aquaguard;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Appends every finding to plugins/AquaGuard/flags.log. Phase 0: the file rotates when it exceeds
 * flags-log.max-mb, keeping flags-log.keep old copies (flags.log.1 is the newest).
 */
public final class FlagLogger {

    private final AquaGuard plugin;
    private final File file;
    private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AquaGuard-FlagLog");
        t.setDaemon(true);
        return t;
    });

    public FlagLogger(AquaGuard plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "flags.log");
    }

    public void log(String line) {
        exec.execute(() -> write(line));
    }

    private void write(String line) {
        try {
            plugin.getDataFolder().mkdirs();
            long maxBytes = plugin.getConfig().getLong("flags-log.max-mb", 5) * 1024L * 1024L;
            int keep = Math.max(1, plugin.getConfig().getInt("flags-log.keep", 3));
            if (file.exists() && file.length() >= maxBytes) rotate(keep);
            try (PrintWriter w = new PrintWriter(new FileWriter(file, true))) {
                w.println(line);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write flags.log: " + e.getMessage());
        }
    }

    private void rotate(int keep) {
        File dir = plugin.getDataFolder();
        File oldest = new File(dir, "flags.log." + keep);
        if (oldest.exists()) oldest.delete();
        for (int i = keep - 1; i >= 1; i--) {
            File f = new File(dir, "flags.log." + i);
            if (f.exists()) f.renameTo(new File(dir, "flags.log." + (i + 1)));
        }
        file.renameTo(new File(dir, "flags.log.1"));
    }

    public void close() {
        exec.shutdown();
        try { exec.awaitTermination(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }
}
