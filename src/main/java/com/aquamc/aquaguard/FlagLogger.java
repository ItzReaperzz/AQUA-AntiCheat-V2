package com.aquamc.aquaguard;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Appends every finding (alert, shadow or muted) to plugins/AquaGuard/flags.log for staff review. */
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
        exec.execute(() -> {
            try {
                plugin.getDataFolder().mkdirs();
                try (PrintWriter w = new PrintWriter(new FileWriter(file, true))) {
                    w.println(line);
                }
            } catch (IOException e) {
                plugin.getLogger().warning("Could not write flags.log: " + e.getMessage());
            }
        });
    }

    public void close() {
        exec.shutdown();
        try { exec.awaitTermination(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
    }
}
