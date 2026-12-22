package com.aquamc.aquaguard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Feeds a text trace through the SAME Pipeline the server uses, so detections can be tested on recorded or
 * synthetic input. Trace grammar (one command per line, '#' starts a comment):
 *   HOTBAR <slot> <MATERIAL>        set a hotbar slot (MATERIAL "" = empty)
 *   PING <ms> <spread>              ping samples; lag gate uses these
 *   <t> ATTACK | SWING | TICK       arm swing / attack / end of client tick
 *   <t> SLOT <n> | USE | LAUNCH     hotbar change / use-item packet / projectile launch
 *   <t> MOVE <x> <y> <z> <ground>   position update
 * Before the first timed line, 45 warm-up ticks run so the tick-marker trust rule is satisfied.
 */
public final class ReplayRunner {

    public record Hit(String check, Severity severity, String info, long at) { }

    private ReplayRunner() { }

    public static List<Hit> run(List<String> lines) {
        List<Hit> hits = new ArrayList<>();
        long[] clock = {0};
        FindingSink sink = new FindingSink() {
            @Override public void onFinding(com.aquamc.aquaguard.checks.Check check, PlayerData d, Finding f) {
                hits.add(new Hit(check.name(), f.severity(), f.info(), clock[0]));
            }
            @Override public void onCheckError(String check, Throwable t) {
                throw new AssertionError("check " + check + " threw", t);
            }
        };
        CheckManager checks = new CheckManager(new TestConfig(java.util.Map.of()), new ArrayList<>());
        Pipeline pipe = new Pipeline(checks, sink);
        LagGate gate = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.nameUUIDFromBytes("replay".getBytes()), "Replay");
        d.syncSlot(0);
        d.modern = true;
        String[] hotbar = new String[9];
        Arrays.fill(hotbar, "");
        d.hotbar = hotbar.clone();

        boolean warmed = false;
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");

            if (p[0].equals("HOTBAR")) {
                hotbar[Integer.parseInt(p[1])] = p.length > 2 ? p[2] : "";
                d.hotbar = hotbar.clone();
                continue;
            }
            if (p[0].equals("PING")) {
                int ms = Integer.parseInt(p[1]);
                int spread = Integer.parseInt(p[2]);
                d.addPing(ms);
                d.addPing(ms + spread);
                continue;
            }

            long t = Long.parseLong(p[0]);
            if (!warmed) {
                warmed = true;
                for (int i = 0; i < 45; i++) {
                    long wt = t - 2250 + i * 50L;
                    clock[0] = wt;
                    pipe.tickEnd(d, wt, gate);
                }
            }
            clock[0] = t;
            switch (p[1]) {
                case "ATTACK" -> pipe.action(d, new Action(Action.Type.ATTACK, -1, t));
                case "SWING" -> pipe.action(d, new Action(Action.Type.SWING, -1, t));
                case "SLOT" -> pipe.action(d, new Action(Action.Type.SLOT, Integer.parseInt(p[2]), t));
                case "USE" -> pipe.use(d, t, d.currentSlot());
                case "LAUNCH" -> pipe.launch(d, t);
                case "MOVE" -> pipe.move(d, t, true, Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Double.parseDouble(p[4]), Boolean.parseBoolean(p[5]));
                case "TICK" -> pipe.tickEnd(d, t, gate);
                default -> throw new IllegalArgumentException("unknown trace command: " + line);
            }
        }
        return hits;
    }
}
