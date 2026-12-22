package com.aquamc.aquaguard;

/** Per-check configuration. Mode SHADOW writes to flags.log and counts only; ALERT also notifies staff. */
public record CheckSettings(String name, boolean enabled, Mode mode, Thresholds thresholds) {
    public enum Mode { SHADOW, ALERT }

    public CheckSettings {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("name");
        if (thresholds == null) throw new IllegalArgumentException("thresholds");
        if (mode == null) mode = Mode.SHADOW;
    }

    /** True only when the check is enabled and allowed to alert staff. There is no punishment path. */
    public boolean alerts() { return enabled && mode == Mode.ALERT; }
}
