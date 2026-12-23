package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Feeds a text trace through the SAME Pipeline the server uses. A simulated server clock ticks every 50 ms and
 * sends a heartbeat every 100 ms. Client tick markers are generated every CLIENTSTEP ms (default 50) unless
 * SUPPRESS is active. Server ticks for Bukkit-style events are time / 50.
 *
 * Trace grammar (one command per line, '#' comments):
 *   HOTBAR <slot> <MATERIAL>         hotbar contents ("" = empty)
 *   PING <ms> <spread>               ping samples
 *   SUPPRESS / RESUME                stop / restart client tick markers (server clock keeps running)
 *   CLIENTSTEP <ms>                  client tick marker interval (default 50; 40 simulates a 1.25x timer)
 *   <t> TICK                         explicit client tick end
 *   <t> ATTACK | SWING | SLOT <n> | USE | RELEASE | PACKET | MOVE x y z ground
 *   <t> PLACE | BREAK | OPEN | CLOSE | CLICK | LAUNCH [item]
 *   <t> INVALID <reason words>
 */
public final class ReplayRunner {

    public record Hit(String check, Severity severity, String info, long at, boolean lagSuspect) {
        public boolean eligible() { return !lagSuspect; }
    }

    private ReplayRunner() { }

    /** Server clock + client marker generation. */
    private static final class Sim {
        final PlayerData d;
        final Pipeline pipe;
        final LagGate gate;
        long base, serverClock, nextClient, lastMarker = Long.MIN_VALUE, clientStep = 50;
        boolean suppressed, started;

        Sim(PlayerData d, Pipeline pipe, LagGate gate) {
            this.d = d;
            this.pipe = pipe;
            this.gate = gate;
        }

        void start(long firstEvent) {
            started = true;
            base = firstEvent - 2250;
            serverClock = base;
            nextClient = base + clientStep;
        }

        void advanceTo(long target) {
            while (serverClock + 50 < target) {
                serverClock += 50;
                step();
            }
        }

        void step() {
            if (suppressed) {
                nextClient = serverClock + clientStep;
            } else {
                while (nextClient <= serverClock) {
                    if (nextClient > lastMarker) {
                        pipe.tickEnd(d, nextClient, gate);
                        lastMarker = nextClient;
                    }
                    nextClient += clientStep;
                }
            }
            if (((serverClock - base) / 50) % 2 == 0) pipe.heartbeat(d, serverClock, gate);
        }

        void explicitTick(long t) {
            if (!suppressed && t > lastMarker) {
                pipe.tickEnd(d, t, gate);
                lastMarker = t;
                nextClient = t + clientStep;
            }
        }
    }

    public static List<Hit> run(List<String> lines) {
        return run(lines, Map.of());
    }

    /** Same as run(lines) with per-check configuration overrides, e.g. "checks.FastPlace.min-gap-ms" -> 80. */
    public static List<Hit> run(List<String> lines, Map<String, ?> config) {
        List<Hit> hits = new ArrayList<>();
        long[] clock = {0};
        FindingSink sink = new FindingSink() {
            @Override public void onFinding(Check check, PlayerData d, Finding f) {
                hits.add(new Hit(check.name(), f.severity(), f.info(), clock[0], f.lagSuspect()));
            }
            @Override public void onCheckError(String check, Throwable t) {
                throw new AssertionError("check " + check + " threw", t);
            }
        };
        CheckManager checks = new CheckManager(new TestConfig(config), new ArrayList<>());
        Pipeline pipe = new Pipeline(checks, sink);
        LagGate gate = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.nameUUIDFromBytes("replay".getBytes()), "Replay");
        d.syncSlot(0);
        d.modern = true;
        String[] hotbar = new String[9];
        Arrays.fill(hotbar, "");
        d.hotbar = hotbar.clone();
        Sim sim = new Sim(d, pipe, gate);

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
            if (p[0].equals("SUPPRESS")) { sim.suppressed = true; continue; }
            if (p[0].equals("RESUME")) { sim.suppressed = false; continue; }
            if (p[0].equals("CLIENTSTEP")) { sim.clientStep = Long.parseLong(p[1]); continue; }

            long t = Long.parseLong(p[0]);
            if (!sim.started) sim.start(t);
            sim.advanceTo(t);
            clock[0] = t;
            switch (p[1]) {
                case "TICK" -> sim.explicitTick(t);
                case "ATTACK" -> pipe.action(d, new Action(Action.Type.ATTACK, -1, t));
                case "SWING" -> pipe.action(d, new Action(Action.Type.SWING, -1, t));
                case "SLOT" -> pipe.action(d, new Action(Action.Type.SLOT, Integer.parseInt(p[2]), t));
                case "USE" -> pipe.use(d, t, d.currentSlot());
                case "RELEASE" -> pipe.release(d, t);
                case "PACKET" -> pipe.packet(d, t);
                case "INVALID" -> pipe.invalid(d, String.join(" ", Arrays.copyOfRange(p, 2, p.length)));
                case "MOVE" -> pipe.move(d, t, true, Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Double.parseDouble(p[4]), Boolean.parseBoolean(p[5]));
                case "PLACE" -> pipe.place(d, t / 50);
                case "BREAK" -> pipe.breakBlock(d, t / 50);
                case "OPEN" -> pipe.containerOpen(d, t, t / 50);
                case "CLOSE" -> pipe.containerClose(d, t);
                case "CLICK" -> pipe.containerClick(d, t / 50);
                case "LAUNCH" -> pipe.launch(d, t, t / 50, p.length > 2 ? p[2] : "ENDER_PEARL");
                default -> throw new IllegalArgumentException("unknown trace command: " + line);
            }
        }
        return hits;
    }
}
