package com.aquamc.aquaguard;

import java.util.Map;

/**
 * Per-check configuration: enabled, mode, thresholds and named numeric parameters (checks.<Name>.<param>).
 * Mode SHADOW logs and counts only; ALERT also notifies staff. There is no punishment path.
 */
public record CheckSettings(String name, boolean enabled, Mode mode, Thresholds thresholds, Map<String, Double> params) {

    public enum Mode { SHADOW, ALERT }

    public CheckSettings {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("name");
        if (thresholds == null) throw new IllegalArgumentException("thresholds");
        if (mode == null) mode = Mode.SHADOW;
        params = params == null ? Map.of() : Map.copyOf(params);
    }

    public CheckSettings(String name, boolean enabled, Mode mode, Thresholds thresholds) {
        this(name, enabled, mode, thresholds, Map.of());
    }

    /** True only when enabled and allowed to alert staff. */
    public boolean alerts() { return enabled && mode == Mode.ALERT; }

    public double param(String key, double def) {
        Double v = params.get(key);
        return v == null ? def : v;
    }
}
