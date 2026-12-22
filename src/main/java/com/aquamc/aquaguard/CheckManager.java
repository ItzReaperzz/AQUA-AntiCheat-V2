package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;
import com.aquamc.aquaguard.checks.LungeSwapCheck;
import com.aquamc.aquaguard.checks.MaceSwapCheck;
import com.aquamc.aquaguard.checks.NoSwingThrowCheck;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Owns the implemented checks and their per-check settings. Pure logic, no Bukkit. */
public final class CheckManager {

    /** Defaults for every implemented check. Adding a check means adding its defaults here and in config.yml. */
    public static final Map<String, SettingsLoader.Defaults> DEFAULTS = Map.of(
            "LungeSwap", new SettingsLoader.Defaults(60, 3, 5, 8),
            "NoSwingThrow", new SettingsLoader.Defaults(120, 3, 5, 8),
            "MaceSwap", new SettingsLoader.Defaults(60, 2, 4, 6));

    private final List<Check> checks;
    private volatile Map<String, CheckSettings> settings = Map.of();

    public CheckManager(ConfigSource cfg, List<String> warnings) {
        this.checks = List.of(
                new LungeSwapCheck(thresholdsFor("LungeSwap")),
                new NoSwingThrowCheck(thresholdsFor("NoSwingThrow")),
                new MaceSwapCheck(thresholdsFor("MaceSwap")));
        reload(cfg, warnings);
    }

    private Supplier<Thresholds> thresholdsFor(String name) {
        return () -> settings.get(name).thresholds();
    }

    /** Re-reads every check's settings. Checks pick up new thresholds on their next call. */
    public void reload(ConfigSource cfg, List<String> warnings) {
        Map<String, CheckSettings> m = new LinkedHashMap<>();
        for (Check c : checks) {
            m.put(c.name(), SettingsLoader.load(c.name(), DEFAULTS.get(c.name()), cfg, warnings));
        }
        settings = Collections.unmodifiableMap(m);
    }

    public CheckSettings settings(String name) { return settings.get(name); }

    public List<Check> all() { return checks; }

    /** Runs every enabled check on one finished client tick. A throwing check is reported and skipped. */
    public void run(PlayerData d, TickContext ctx, long now, boolean ok, FindingSink sink) {
        for (Check check : checks) {
            CheckSettings s = settings.get(check.name());
            if (s == null || !s.enabled()) continue;
            try {
                Finding f = check.onTick(d, ctx, now, ok);
                if (f != null) sink.onFinding(check, d, f);
                for (Finding extra : check.afterTick(d, now)) sink.onFinding(check, d, extra);
            } catch (Throwable t) {
                sink.onCheckError(check.name(), t);
            }
        }
    }

    /** A pearl or wind charge was launched by this player. */
    public void onLaunch(PlayerData d, long now, FindingSink sink) {
        for (Check check : checks) {
            CheckSettings s = settings.get(check.name());
            if (s == null || !s.enabled()) continue;
            try {
                for (Finding f : check.onLaunch(d, now)) sink.onFinding(check, d, f);
            } catch (Throwable t) {
                sink.onCheckError(check.name(), t);
            }
        }
    }
}
