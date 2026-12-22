package com.aquamc.aquaguard;

/** One thing the client did inside a client tick, in packet order. RELEASE = released an item (bow draw end, eating end). */
public record Action(Type type, int slot, long at) {
    public enum Type { SWING, ATTACK, USE_ITEM, SLOT, RELEASE }
}
