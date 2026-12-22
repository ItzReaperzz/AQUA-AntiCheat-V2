package com.aquamc.aquaguard;

import java.util.List;
import java.util.Locale;

/**
 * Reads checks.<name>.* with safe fallbacks. Any unknown mode becomes SHADOW. Invalid thresholds fall back
 * to defaults. Every problem is added to warnings so /aquaguard reload can show it.
 */
public final class SettingsLoader {

    public record Defaults(long windowSeconds, int low, int medium, int high) { }

    private SettingsLoader() { }

    public static CheckSettings load(String name, Defaults d, ConfigSource c, List<String> warnings) {
        String p = "checks." + name + ".";
        boolean enabled = c.getBoolean(p + "enabled", true);

        String modeRaw = c.getString(p + "mode", "shadow").trim().toLowerCase(Locale.ROOT);
        CheckSettings.Mode mode = CheckSettings.Mode.SHADOW;
        if (modeRaw.equals("alert")) {
            mode = CheckSettings.Mode.ALERT;
        } else if (!modeRaw.equals("shadow")) {
            warnings.add(name + ": unknown mode '" + modeRaw + "', using shadow");
        }

        long windowS = c.getLong(p + "window-seconds", d.windowSeconds());
        int low = c.getInt(p + "low", d.low());
        int med = c.getInt(p + "medium", d.medium());
        int high = c.getInt(p + "high", d.high());

        if (windowS <= 0) {
            warnings.add(name + ": window-seconds must be > 0, using " + d.windowSeconds());
            windowS = d.windowSeconds();
        }
        if (!(low >= 1 && low <= med && med <= high)) {
            warnings.add(name + ": thresholds must satisfy 1 <= low <= medium <= high, using defaults");
            low = d.low();
            med = d.medium();
            high = d.high();
        }
        return new CheckSettings(name, enabled, mode, new Thresholds(windowS * 1000L, low, med, high));
    }
}
