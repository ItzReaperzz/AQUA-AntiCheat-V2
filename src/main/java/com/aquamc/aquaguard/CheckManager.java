package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;
import com.aquamc.aquaguard.checks.LungeSwapCheck;
import com.aquamc.aquaguard.checks.MaceSwapCheck;
import com.aquamc.aquaguard.checks.NoSwingThrowCheck;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CheckManager {

    private record Settings(boolean enabled, String mode, boolean punishable) { }

    private final AquaGuard plugin;
    private final List<Check> checks;
    private volatile Map<String, Thresholds> thresholds = Map.of();
    private volatile Map<String, Settings> settings = Map.of();

    public CheckManager(AquaGuard plugin) {
        this.plugin = plugin;
        // Register new checks here. Each reads its thresholds from the cached config map.
        this.checks = List.of(
                new LungeSwapCheck(() -> thresholds.get("LungeSwap")),
                new NoSwingThrowCheck(() -> thresholds.get("NoSwingThrow")),
                new MaceSwapCheck(() -> thresholds.get("MaceSwap"))
        );
        reload();
    }

    /** Re-reads config.yml into immutable maps (safe to read from Netty threads). */
    public void reload() {
        Map<String, Thresholds> thr = new HashMap<>();
        Map<String, Settings> set = new HashMap<>();
        var c = plugin.getConfig();
        for (Check check : checks) {
            String p = "checks." + check.name() + ".";
            thr.put(check.name(), new Thresholds(
                    c.getLong(p + "window-seconds", 60) * 1000L,
                    c.getInt(p + "low", 3),
                    c.getInt(p + "medium", 5),
                    c.getInt(p + "high", 8)));
            set.put(check.name(), new Settings(
                    c.getBoolean(p + "enabled", true),
                    c.getString(p + "mode", "alert").toLowerCase(),
                    c.getBoolean(p + "punishable", false)));
        }
        this.thresholds = Map.copyOf(thr);
        this.settings = Map.copyOf(set);
    }

    public boolean enabled(Check c) { return settings.get(c.name()).enabled(); }
    public String mode(Check c) { return settings.get(c.name()).mode(); }
    public boolean punishable(Check c) { return settings.get(c.name()).punishable(); }
    public List<Check> all() { return checks; }

    /** Runs every enabled check on one finished client tick. */
    public void run(PlayerData data, TickContext ctx, long now, boolean ok) {
        for (Check check : checks) {
            if (!enabled(check)) continue;
            try {
                Finding f = check.onTick(data, ctx, now, ok);
                if (f != null) plugin.violations().flag(check, data, f);
                for (Finding extra : check.afterTick(data, now)) plugin.violations().flag(check, data, extra);
            } catch (Throwable t) {
                // A broken check must never kick players or crash the pipeline.
                plugin.getLogger().warning("Check " + check.name() + " threw: " + t);
            }
        }
    }

    /** Main-thread notification: a pearl / wind charge was launched by this player. */
    public void onLaunch(PlayerData data, long now) {
        for (Check check : checks) {
            if (!enabled(check)) continue;
            try {
                for (Finding f : check.onLaunch(data, now)) plugin.violations().flag(check, data, f);
            } catch (Throwable t) {
                plugin.getLogger().warning("Check " + check.name() + " threw: " + t);
            }
        }
    }
}
