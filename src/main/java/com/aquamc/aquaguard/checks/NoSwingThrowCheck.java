package com.aquamc.aquaguard.checks;

import com.aquamc.aquaguard.Action;
import com.aquamc.aquaguard.Finding;
import com.aquamc.aquaguard.PlayerData;
import com.aquamc.aquaguard.Thresholds;
import com.aquamc.aquaguard.TickContext;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

/**
 * Silent throw / auto pearl catch: a pearl or wind charge actually launches, but the client sent no arm swing
 * after the use-item packet in that tick. A use that was rejected by the item cooldown (no launch) is ignored,
 * so a launch is always matched to the latest use that came before it.
 */
public final class NoSwingThrowCheck extends Check {

    public NoSwingThrowCheck(Supplier<Thresholds> thresholds) {
        super("NoSwingThrow", thresholds);
    }

    static boolean isThrowable(String material) {
        return material.equals("ENDER_PEARL") || material.equals("WIND_CHARGE");
    }

    @Override
    public Finding onTick(PlayerData data, TickContext ctx, long now, boolean ok) {
        List<Action> acts = ctx.actions();
        for (int i = 0; i < acts.size(); i++) {
            Action a = acts.get(i);
            if (a.type() != Action.Type.USE_ITEM) continue;

            String item = ctx.held(a.slot());
            boolean swung = false;
            for (int j = i + 1; j < acts.size(); j++) {
                if (acts.get(j).type() == Action.Type.SWING) { swung = true; break; }
            }
            data.evaluateUse(a.at(), isThrowable(item), swung, ok, item);
        }
        return null; // findings are produced once a launch is matched (afterTick / onLaunch)
    }

    @Override
    public List<Finding> afterTick(PlayerData data, long now) {
        return resolve(data, now);
    }

    @Override
    public List<Finding> onLaunch(PlayerData data, long now) {
        synchronized (data.throwLock) {
            data.launches.addLast(now);
        }
        return resolve(data, now);
    }

    private List<Finding> resolve(PlayerData data, long now) {
        List<Finding> out = new ArrayList<>();
        synchronized (data.throwLock) {
            while (!data.uses.isEmpty() && now - data.uses.peekFirst().at > 5000) data.uses.pollFirst();
            while (!data.launches.isEmpty() && now - data.launches.peekFirst() > 5000) data.launches.pollFirst();

            Iterator<Long> it = data.launches.iterator();
            while (it.hasNext()) {
                long launchAt = it.next();

                PlayerData.ThrowUse match = null;
                for (Iterator<PlayerData.ThrowUse> di = data.uses.descendingIterator(); di.hasNext(); ) {
                    PlayerData.ThrowUse u = di.next();
                    if (u.at <= launchAt) { match = u; break; }
                }
                if (match == null) { it.remove(); continue; }   // launch not caused by a client use (dispenser, plugin...)
                if (!match.evaluated) continue;                 // wait for that tick to end, then retry
                it.remove();

                if (match.throwable && match.valid && !match.swung && !match.counted) {
                    match.counted = true;
                    Finding f = finding(data, match.item.toLowerCase() + " launched without an arm swing", now);
                    if (f != null) out.add(f);
                }
            }
        }
        return out;
    }
}
