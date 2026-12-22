package com.aquamc.aquaguard;

import java.util.List;

/** Everything a check needs to judge one client tick. */
public record TickContext(List<Action> actions, int slotAtStart, double fallDistance, String[] hotbar) {

    /** Material name of the item in a hotbar slot (as of the last sample), or "" if unknown/empty. */
    public String held(int slot) {
        return slot >= 0 && slot < hotbar.length && hotbar[slot] != null ? hotbar[slot] : "";
    }
}
