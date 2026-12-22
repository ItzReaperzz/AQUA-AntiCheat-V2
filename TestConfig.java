package com.aquamc.aquaguard;

import java.util.Map;

/** In-memory ConfigSource for tests. */
final class TestConfig implements ConfigSource {
    private final Map<String, ?> m;

    TestConfig(Map<String, ?> m) { this.m = m; }

    public boolean getBoolean(String p, boolean d) { Object v = m.get(p); return v instanceof Boolean b ? b : d; }
    public int getInt(String p, int d) { Object v = m.get(p); return v instanceof Number n ? n.intValue() : d; }
    public long getLong(String p, long d) { Object v = m.get(p); return v instanceof Number n ? n.longValue() : d; }
    public double getDouble(String p, double d) { Object v = m.get(p); return v instanceof Number n ? n.doubleValue() : d; }
    public String getString(String p, String d) { Object v = m.get(p); return v instanceof String s ? s : d; }
}
