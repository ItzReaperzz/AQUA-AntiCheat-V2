package com.aquamc.aquaguard;

/** Counting window and the counts that give LOW / MEDIUM / HIGH severity. */
public record Thresholds(long windowMs, int low, int medium, int high) {

    /** @return null while the count is below LOW (nothing worth flagging yet). */
    public Severity severity(int count) {
        if (count >= high) return Severity.HIGH;
        if (count >= medium) return Severity.MEDIUM;
        if (count >= low) return Severity.LOW;
        return null;
    }
}
