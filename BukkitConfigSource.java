package com.aquamc.aquaguard;

import org.bukkit.configuration.file.FileConfiguration;

public final class BukkitConfigSource implements ConfigSource {
    private final FileConfiguration c;

    public BukkitConfigSource(FileConfiguration c) { this.c = c; }

    public boolean getBoolean(String p, boolean d) { return c.getBoolean(p, d); }
    public int getInt(String p, int d) { return c.getInt(p, d); }
    public long getLong(String p, long d) { return c.getLong(p, d); }
    public double getDouble(String p, double d) { return c.getDouble(p, d); }
    public String getString(String p, String d) { return c.getString(p, d); }
}
