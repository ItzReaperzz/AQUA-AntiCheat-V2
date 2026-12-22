package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;

/** Receives every finding. The plugin uses this to log, count shadow hits and alert. Tests collect them. */
public interface FindingSink {
    void onFinding(Check check, PlayerData data, Finding f);

    default void onCheckError(String check, Throwable t) { }
}
