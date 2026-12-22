package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Action;
import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.function.Supplier;

/**
 * Auto-lunge: a spear jab (attack with a spear in hand) followed by a different hotbar slot
 * being selected before the SAME client tick ends. A human swapping normally does it on the next tick.
 */
public final class LungeSwapCheck extends Check {

    public LungeSwapCheck(Supplier<Thresholds> thresholds) {
        super("LungeSwap", thresholds);
    }

    static boolean isSpear(String material) {
        return material.endsWith("_SPEAR");
    }

    @Override
    public Finding onTick(PlayerData data, TickContext ctx, long now, boolean ok) {
        if (!ok) return null;

        int slot = ctx.slotAtStart();
        boolean jabbed = false;
        int jabSlot = -1;

        for (Action a : ctx.actions()) {
            switch (a.type()) {
                case ATTACK -> {
                    if (isSpear(ctx.held(slot))) {
                        jabbed = true;
                        jabSlot = slot;
                    }
                }
                case SLOT -> {
                    if (jabbed && a.slot() != jabSlot) {
                        return finding(data, "spear jab then slot swap inside one tick", now);
                    }
                    slot = a.slot();
                }
                default -> { }
            }
        }
        return null;
    }
}
