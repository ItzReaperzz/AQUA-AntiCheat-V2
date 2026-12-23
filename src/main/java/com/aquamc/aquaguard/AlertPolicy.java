package com.aquamc.aquaguard;

/** Decides whether a finding may notify staff. Pure logic so it can be unit-tested. */
public final class AlertPolicy {
    private AlertPolicy() { }

    /** Only alert-mode checks, and only findings not marked as lag-suspect, can reach staff. */
    public static boolean eligibleForAlert(Finding f, CheckSettings s) {
        return s != null && s.alerts() && !f.lagSuspect();
    }
}
