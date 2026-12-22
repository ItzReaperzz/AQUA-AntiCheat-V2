package com.aquamc.aquaguard;

/** Minimal config reader so the detection logic does not depend on Bukkit (tests pass a Map). */
public interface ConfigSource {
    boolean getBoolean(String path, boolean def);
    int getInt(String path, int def);
    long getLong(String path, long def);
    double getDouble(String path, double def);
    String getString(String path, String def);
}
