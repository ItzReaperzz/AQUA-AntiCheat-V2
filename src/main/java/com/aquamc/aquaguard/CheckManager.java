package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.ActionInGuiCheck;
import com.aquamc.aquaguard.checks.AutoClickerMetronomeCheck;
import com.aquamc.aquaguard.checks.AutoClickerSustainedCheck;
import com.aquamc.aquaguard.checks.Check;
import com.aquamc.aquaguard.checks.ChestStealerCheck;
import com.aquamc.aquaguard.checks.FastBowCheck;
import com.aquamc.aquaguard.checks.FastBreakCheck;
import com.aquamc.aquaguard.checks.FastPlaceCheck;
import com.aquamc.aquaguard.checks.FastProjectileCheck;
import com.aquamc.aquaguard.checks.InvalidPacketsCheck;
import com.aquamc.aquaguard.checks.LungeSwapCheck;
import com.aquamc.aquaguard.checks.MaceSwapCheck;
import com.aquamc.aquaguard.checks.NoSwingCheck;
import com.aquamc.aquaguard.checks.NoSwingThrowCheck;
import com.aquamc.aquaguard.checks.PacketFloodCheck;
import com.aquamc.aquaguard.checks.TickStreamAnomalyCheck;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Owns the implemented checks and their per-check settings. Pure logic, no Bukkit. */
public final class CheckManager {

    /** Defaults for every implemented check. Each check's values also appear in config.yml. */
    public static final Map<String, SettingsLoader.Defaults> DEFAULTS = Map.ofEntries(
            Map.entry("LungeSwap", SettingsLoader.Defaults.of(60, 3, 5, 8)),
            Map.entry("NoSwingThrow", SettingsLoader.Defaults.of(120, 3, 5, 8)),
            Map.entry("MaceSwap", SettingsLoader.Defaults.of(60, 2, 4, 6)),
            Map.entry("InvalidPackets", SettingsLoader.Defaults.of(60, 1, 3, 5)),
            Map.entry("PacketFlood", new SettingsLoader.Defaults(60, 1, 3, 6, Map.of("max-packets-per-second", 150.0))),
            Map.entry("NoSwing", SettingsLoader.Defaults.of(60, 3, 6, 10)),
            Map.entry("FastPlace", new SettingsLoader.Defaults(60, 3, 6, 10, Map.of("min-gap-ms", 150.0))),
            Map.entry("FastBreak", new SettingsLoader.Defaults(60, 3, 6, 10, Map.of("same-tick-run", 2.0))),
            Map.entry("TickStreamAnomaly", new SettingsLoader.Defaults(60, 1, 2, 3, Map.of(
                    "window-ms", 2000.0, "expected-markers", 40.0, "tolerance", 0.10, "persistence-windows", 3.0))),
            Map.entry("FastBow", new SettingsLoader.Defaults(120, 1, 2, 3, Map.of("min-draw-ms", 900.0))),
            Map.entry("FastProjectile", new SettingsLoader.Defaults(60, 3, 6, 10, Map.of("min-gap-ms", 800.0))),
            Map.entry("ChestStealer", new SettingsLoader.Defaults(120, 1, 2, 3, Map.of(
                    "window-ms", 2000.0, "min-gap-ms", 80.0, "min-fast-gaps", 4.0))),
            Map.entry("ActionInGui", new SettingsLoader.Defaults(60, 1, 3, 5, Map.of("grace-ms", 250.0))),
            Map.entry("AutoClickerMetronome", new SettingsLoader.Defaults(120, 1, 2, 3, Map.of(
                    "sample-gaps", 80.0, "min-agreement", 0.97))),
            Map.entry("AutoClickerSustained", new SettingsLoader.Defaults(60, 1, 2, 3, Map.of(
                    "window-ticks", 120.0, "max-clicks-window", 96.0))));

    private final List<Check> checks;
    private volatile Map<String, CheckSettings> settings = Map.of();

    public CheckManager(ConfigSource cfg, List<String> warnings) {
        this.checks = List.of(
                new LungeSwapCheck(thresholdsFor("LungeSwap")),
                new NoSwingThrowCheck(thresholdsFor("NoSwingThrow")),
                new MaceSwapCheck(thresholdsFor("MaceSwap")),
                new InvalidPacketsCheck(thresholdsFor("InvalidPackets"), paramsFor("InvalidPackets")),
                new PacketFloodCheck(thresholdsFor("PacketFlood"), paramsFor("PacketFlood")),
                new NoSwingCheck(thresholdsFor("NoSwing"), paramsFor("NoSwing")),
                new FastPlaceCheck(thresholdsFor("FastPlace"), paramsFor("FastPlace")),
                new FastBreakCheck(thresholdsFor("FastBreak"), paramsFor("FastBreak")),
                new FastBowCheck(thresholdsFor("FastBow"), paramsFor("FastBow")),
                new FastProjectileCheck(thresholdsFor("FastProjectile"), paramsFor("FastProjectile")),
                new ChestStealerCheck(thresholdsFor("ChestStealer"), paramsFor("ChestStealer")),
                new ActionInGuiCheck(thresholdsFor("ActionInGui"), paramsFor("ActionInGui")),
                new AutoClickerMetronomeCheck(thresholdsFor("AutoClickerMetronome"), paramsFor("AutoClickerMetronome")),
                new AutoClickerSustainedCheck(thresholdsFor("AutoClickerSustained"), paramsFor("AutoClickerSustained")),
                new TickStreamAnomalyCheck(thresholdsFor("TickStreamAnomaly"), paramsFor("TickStreamAnomaly")));
        reload(cfg, warnings);
    }

    private Supplier<Thresholds> thresholdsFor(String name) {
        return () -> settings.get(name).thresholds();
    }

    private Supplier<Map<String, Double>> paramsFor(String name) {
        return () -> settings.get(name).params();
    }

    /** Re-reads every check's settings. Checks pick up new values on their next call. */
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
                for (Finding f : check.evaluate(d, ctx, now, ok)) sink.onFinding(check, d, f);
                for (Finding f : check.afterTick(d, now)) sink.onFinding(check, d, f);
            } catch (Throwable t) {
                sink.onCheckError(check.name(), t);
            }
        }
    }

    /** Server-clock heartbeat for every enabled check (see Check.onHeartbeat). */
    public void heartbeat(PlayerData d, long now, FindingSink sink) {
        for (Check check : checks) {
            CheckSettings s = settings.get(check.name());
            if (s == null || !s.enabled()) continue;
            try {
                for (Finding f : check.onHeartbeat(d, now)) sink.onFinding(check, d, f);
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
