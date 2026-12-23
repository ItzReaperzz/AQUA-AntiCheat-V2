package com.aquamc.aquaguard;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch A: cheat, legit, lag and per-check config tests. Lag tests now check the audit fix: a bad connection must
 * not silence a check; its findings are logged as lagSuspect and never alert.
 */
class BatchATest {

    static long hits(List<ReplayRunner.Hit> hs, String check) {
        return hs.stream().filter(h -> h.check().equals(check)).count();
    }

    static long eligible(List<ReplayRunner.Hit> hs, String check) {
        return hs.stream().filter(h -> h.check().equals(check) && h.eligible()).count();
    }

    static List<ReplayRunner.Hit> run(List<String> l) { return ReplayRunner.run(l); }

    static List<String> start(String... extra) {
        List<String> l = new ArrayList<>();
        l.add("PING 60 4");
        for (String s : extra) l.add(s);
        return l;
    }

    // ---- InvalidPackets ----
    @Test void invalidPacketsFlagsNonFinitePosition() {
        assertEquals(1L, hits(run(start("1000 INVALID non-finite position", "1000 TICK")), "InvalidPackets"));
    }
    @Test void invalidPacketsIgnoresCleanStream() {
        assertEquals(0L, hits(run(start("1000 TICK", "1050 TICK")), "InvalidPackets"));
    }

    // ---- PacketFlood (lag-sensitive: bursts are logged as lagSuspect, never alerted) ----
    @Test void packetFloodFlagsAboveRate() {
        List<String> l = start();
        for (int i = 0; i < 250; i++) l.add((1000 + i * 4) + " PACKET");
        l.add("2000 TICK");
        assertTrue(eligible(run(l), "PacketFlood") >= 1);
    }
    @Test void packetFloodNormalRateIsQuiet() {
        List<String> l = start();
        for (int i = 0; i < 20; i++) l.add((1000 + i * 50) + " PACKET");
        l.add("2000 TICK");
        assertEquals(0L, hits(run(l), "PacketFlood"));
    }
    @Test void packetFloodUnderHighPingIsLoggedNotAlerted() {
        List<String> l = new ArrayList<>(List.of("PING 60 300"));
        for (int i = 0; i < 250; i++) l.add((1000 + i * 4) + " PACKET");
        l.add("2000 TICK");
        assertTrue(hits(run(l), "PacketFlood") >= 1, "finding must still be produced");
        assertEquals(0L, eligible(run(l), "PacketFlood"), "lag-suspect finding must not alert");
    }

    // ---- NoSwing (tick-based: not lag-sensitive) ----
    @Test void noSwingFlagsAttacksWithoutSwing() {
        List<String> l = start("1000 ATTACK", "1000 TICK", "1100 ATTACK", "1100 TICK", "1200 ATTACK", "1200 TICK");
        assertTrue(hits(run(l), "NoSwing") >= 1);
    }
    @Test void noSwingLegitSwingBeforeAttackIsQuiet() {
        List<String> l = start();
        for (int i = 0; i < 5; i++) {
            long t = 1000 + i * 100;
            l.add(t + " SWING"); l.add(t + " ATTACK"); l.add(t + " TICK");
        }
        assertEquals(0L, hits(run(l), "NoSwing"));
    }
    @Test void noSwingIsNotSilencedByHighPing() {
        List<String> l = new ArrayList<>(List.of("PING 60 300",
                "1000 ATTACK", "1000 TICK", "1100 ATTACK", "1100 TICK", "1200 ATTACK", "1200 TICK"));
        assertTrue(eligible(run(l), "NoSwing") >= 1, "tick-based check must still run under high ping");
    }

    // ---- FastPlace (server ticks; zero-tick gaps ignored; 3-tick threshold = flags 1-2 tick gaps) ----
    @Test void fastPlaceFlagsTooShortGaps() {
        // 100 ms apart = 2 ticks
        assertTrue(hits(run(start("1000 PLACE", "1100 PLACE", "1200 PLACE", "1300 PLACE", "1300 TICK")), "FastPlace") >= 1);
    }
    @Test void fastPlaceLegitVanillaSpacingIsQuiet() {
        // 200 ms apart = 4 ticks (vanilla delay)
        assertEquals(0L, hits(run(start("1000 PLACE", "1200 PLACE", "1400 PLACE", "1600 PLACE", "1600 TICK")), "FastPlace"));
    }
    @Test void fastPlaceSameTickBunchingIsIgnored() {
        assertEquals(0L, hits(run(start("1000 PLACE", "1010 PLACE", "1020 PLACE", "1030 PLACE", "1030 TICK")), "FastPlace"));
    }
    @Test void fastPlaceOneTickMarginAgainstJitter() {
        // 150 ms = 3 ticks is at the threshold, not below it
        assertEquals(0L, hits(run(start("1000 PLACE", "1150 PLACE", "1300 PLACE", "1450 PLACE", "1450 TICK")), "FastPlace"));
    }
    @Test void fastPlaceUnderHighPingIsLoggedNotAlerted() {
        List<String> l = List.of("PING 60 300", "1000 PLACE", "1100 PLACE", "1200 PLACE", "1300 PLACE", "1300 TICK");
        assertTrue(hits(run(l), "FastPlace") >= 1);
        assertEquals(0L, eligible(run(l), "FastPlace"));
    }
    @Test void fastPlaceThresholdIsConfigurable() {
        List<String> l = start("1000 PLACE", "1100 PLACE", "1200 PLACE", "1300 PLACE", "1300 TICK");
        assertEquals(0L, hits(ReplayRunner.run(l, Map.of("checks.FastPlace.min-gap-ms", 80.0)), "FastPlace"));
    }

    // ---- FastBreak (runs of same-tick breaks) ----
    @Test void fastBreakFlagsSameTickRuns() {
        // three separate same-tick runs (LOW threshold is 3 findings)
        List<String> l = start("1000 BREAK", "1020 BREAK", "1040 BREAK",
                "1200 BREAK", "1220 BREAK", "1240 BREAK",
                "1400 BREAK", "1420 BREAK", "1440 BREAK", "1500 TICK");
        assertTrue(hits(run(l), "FastBreak") >= 1);
    }
    @Test void fastBreakSingleSameTickPairIsQuiet() {
        // one pair in one tick, then a normal break: run of 1 only
        assertEquals(0L, hits(run(start("1000 BREAK", "1010 BREAK", "1100 BREAK", "1200 BREAK", "1300 TICK")), "FastBreak"));
    }
    @Test void fastBreakLegitOnePerTickIsQuiet() {
        assertEquals(0L, hits(run(start("1000 BREAK", "1050 BREAK", "1100 BREAK", "1150 BREAK", "1150 TICK")), "FastBreak"));
    }

    // ---- FastBow (lag-sensitive) ----
    @Test void fastBowFlagsEarlyRelease() {
        assertEquals(1L, hits(run(start("HOTBAR 0 BOW", "1000 USE", "1000 TICK", "1500 RELEASE", "1500 TICK")), "FastBow"));
    }
    @Test void fastBowFullDrawIsQuiet() {
        assertEquals(0L, hits(run(start("HOTBAR 0 BOW", "1000 USE", "1000 TICK", "2200 RELEASE", "2200 TICK")), "FastBow"));
    }
    @Test void fastBowUnderHighPingIsLoggedNotAlerted() {
        List<String> l = List.of("PING 60 300", "HOTBAR 0 BOW", "1000 USE", "1000 TICK", "1500 RELEASE", "1500 TICK");
        assertTrue(hits(run(l), "FastBow") >= 1);
        assertEquals(0L, eligible(run(l), "FastBow"));
    }
    @Test void fastBowDrawTimeIsConfigurable() {
        assertEquals(0L, hits(ReplayRunner.run(start("HOTBAR 0 BOW", "1000 USE", "1000 TICK", "1500 RELEASE", "1500 TICK"),
                Map.of("checks.FastBow.min-draw-ms", 400.0)), "FastBow"));
    }
    @Test void fastBowIgnoresNonBowItems() {
        assertEquals(0L, hits(run(start("HOTBAR 0 APPLE", "1000 USE", "1000 TICK", "1200 RELEASE", "1200 TICK")), "FastBow"));
    }

    // ---- FastProjectile (server ticks; per item type) ----
    @Test void fastProjectileFlagsSameItemTooSoon() {
        List<String> l = start("1000 LAUNCH ENDER_PEARL", "1000 TICK", "1300 LAUNCH ENDER_PEARL", "1300 TICK",
                "1600 LAUNCH ENDER_PEARL", "1600 TICK", "1900 LAUNCH ENDER_PEARL", "1900 TICK",
                "2200 LAUNCH ENDER_PEARL", "2200 TICK");
        assertTrue(hits(run(l), "FastProjectile") >= 1);
    }
    @Test void fastProjectileDifferentItemsDoNotCountTogether() {
        List<String> l = start("1000 LAUNCH ENDER_PEARL", "1000 TICK", "1100 LAUNCH EGG", "1100 TICK",
                "1200 LAUNCH SNOWBALL", "1200 TICK", "2000 LAUNCH ENDER_PEARL", "2000 TICK", "2100 TICK");
        assertEquals(0L, hits(run(l), "FastProjectile"));
    }
    @Test void fastProjectileUnderHighPingIsLoggedNotAlerted() {
        List<String> l = List.of("PING 60 300", "1000 LAUNCH ENDER_PEARL", "1000 TICK", "1300 LAUNCH ENDER_PEARL", "1300 TICK",
                "1600 LAUNCH ENDER_PEARL", "1600 TICK", "1900 LAUNCH ENDER_PEARL", "1900 TICK");
        assertTrue(hits(run(l), "FastProjectile") >= 1);
        assertEquals(0L, eligible(run(l), "FastProjectile"));
    }

    // ---- ChestStealer (server ticks; zero gaps ignored) ----
    @Test void chestStealerFlagsRapidClicksAfterOpen() {
        // 50 ms apart = 1 tick each
        List<String> l = start("1000 OPEN", "1000 TICK", "1050 CLICK", "1100 CLICK", "1150 CLICK",
                "1200 CLICK", "1250 CLICK", "1300 CLICK", "1400 TICK");
        assertEquals(1L, hits(run(l), "ChestStealer"));
    }
    @Test void chestStealerLegitPaceIsQuiet() {
        List<String> l = start("1000 OPEN", "1000 TICK", "1400 CLICK", "1800 CLICK", "2200 CLICK", "2600 CLICK", "3000 TICK");
        assertEquals(0L, hits(run(l), "ChestStealer"));
    }
    @Test void chestStealerUnderHighPingIsLoggedNotAlerted() {
        List<String> l = List.of("PING 60 300", "1000 OPEN", "1000 TICK", "1050 CLICK", "1100 CLICK", "1150 CLICK",
                "1200 CLICK", "1250 CLICK", "1300 CLICK", "1400 TICK");
        assertTrue(hits(run(l), "ChestStealer") >= 1);
        assertEquals(0L, eligible(run(l), "ChestStealer"));
    }

    // ---- ActionInGui ----
    @Test void actionInGuiFlagsAttackWhileOpen() {
        assertEquals(1L, hits(run(start("1000 OPEN", "1000 TICK", "1500 ATTACK", "1500 TICK")), "ActionInGui"));
    }
    @Test void actionInGuiAfterCloseIsQuiet() {
        assertEquals(0L, hits(run(start("1000 OPEN", "1000 CLOSE", "1000 TICK", "1100 ATTACK", "1100 TICK")), "ActionInGui"));
    }
    @Test void actionInGuiGraceCoversOpenDelay() {
        assertEquals(0L, hits(run(start("1000 OPEN", "1000 TICK", "1100 ATTACK", "1100 TICK")), "ActionInGui"));
    }
    @Test void actionInGuiUnderHighPingIsLoggedNotAlerted() {
        List<String> l = List.of("PING 60 300", "1000 OPEN", "1000 TICK", "1500 ATTACK", "1500 TICK");
        assertTrue(hits(run(l), "ActionInGui") >= 1);
        assertEquals(0L, eligible(run(l), "ActionInGui"));
    }

    // ---- AutoClickerMetronome (ATTACK ticks; mining swings excluded) ----
    @Test void metronomeFlagsIdenticalAttackGaps() {
        List<String> l = start();
        long t = 1000;
        for (int i = 0; i < 90; i++) {
            l.add(t + " ATTACK"); l.add(t + " TICK");
            l.add((t + 50) + " TICK");
            t += 100;
        }
        assertTrue(hits(run(l), "AutoClickerMetronome") >= 1);
    }
    @Test void metronomeIgnoresMiningSwings() {
        List<String> l = start();
        long t = 1000;
        for (int i = 0; i < 90; i++) {
            l.add(t + " SWING"); l.add(t + " TICK");
            l.add((t + 50) + " TICK");
            t += 100;
        }
        assertEquals(0L, hits(run(l), "AutoClickerMetronome"));
    }
    @Test void metronomeRandomHumanGapsAreQuiet() {
        Random rnd = new Random(7);
        List<String> l = start();
        long t = 1000;
        for (int i = 0; i < 90; i++) {
            int g = 1 + rnd.nextInt(3);
            l.add(t + " ATTACK"); l.add(t + " TICK");
            for (int k = 1; k < g; k++) l.add((t + 50L * k) + " TICK");
            t += 50L * g;
        }
        assertEquals(0L, hits(run(l), "AutoClickerMetronome"));
    }

    // ---- AutoClickerSustained (ATTACK ticks; mining excluded) ----
    @Test void sustainedFlagsHighAttackRate() {
        List<String> l = start();
        for (int j = 0; j < 130; j++) {
            long t = 1000 + j * 50L;
            l.add(t + " ATTACK"); l.add(t + " ATTACK"); l.add(t + " TICK");
        }
        assertTrue(hits(run(l), "AutoClickerSustained") >= 1);
    }
    @Test void sustainedMiningSwingsAreIgnored() {
        List<String> l = start();
        for (int j = 0; j < 130; j++) {
            long t = 1000 + j * 50L;
            l.add(t + " SWING"); l.add(t + " SWING"); l.add(t + " TICK");
        }
        assertEquals(0L, hits(run(l), "AutoClickerSustained"));
    }
    @Test void sustainedNormalRateIsQuiet() {
        List<String> l = start();
        for (int j = 0; j < 130; j++) {
            long t = 1000 + j * 50L;
            if (j % 3 == 0) l.add(t + " ATTACK");
            l.add(t + " TICK");
        }
        assertEquals(0L, hits(run(l), "AutoClickerSustained"));
    }
}
