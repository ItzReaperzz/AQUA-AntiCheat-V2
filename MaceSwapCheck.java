package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Action;
import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.function.Supplier;

/**
 * Auto-mace: while falling, the mace is selected, used to hit, and swapped away again inside ONE client tick.
 * Not rated as strong evidence on its own (mouse bindings can do this), so it ships as alert-only and experimental.
 */
public final class MaceSwapCheck extends Check {

    private static final double MIN_FALL = 1.5; // a smash attack needs more than this

    public MaceSwapCheck(Supplier<Thresholds> thresholds) {
        super("MaceSwap", thresholds);
    }

    static boolean isMace(String material) {
        return material.equals("MACE");
    }

    @Override
    public Finding onTick(PlayerData data, TickContext ctx, long now, boolean ok) {
        if (!ok || ctx.fallDistance() < MIN_FALL) return null;

        int slot = ctx.slotAtStart();
        boolean armed = false; // mace was SELECTED during this tick
        boolean hit = false;   // and then used to attack
        int maceSlot = -1;

        for (Action a : ctx.actions()) {
            switch (a.type()) {
                case SLOT -> {
                    if (armed && hit && a.slot() != maceSlot) {
                        return finding(data, "mace select, hit and swap-away inside one tick while falling", now);
                    }
                    slot = a.slot();
                    armed = isMace(ctx.held(slot));
                    maceSlot = armed ? slot : -1;
                    hit = false;
                }
                case ATTACK -> {
                    if (armed && slot == maceSlot) hit = true;
                }
                default -> { }
            }
        }
        return null;
    }
}
