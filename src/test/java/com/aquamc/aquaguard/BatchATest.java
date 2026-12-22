package com.aquamc.aquaguard;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Batch A: every check gets a cheat trace, a legit trace, a lag trace, and a config-override test. */
class BatchATest {

    static long hits(List<ReplayRunner.Hit> hs, String check) {
        return hs.stream().filter(h -> h.check().equals(check)).count();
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

    // ---- PacketFlood ----
    @Test void packetFloodFlagsAboveRate() {
        List<String> l = start();
        for (int i = 0; i < 250; i++) l.add((1000 + i * 4) + " PACKET");
        l.add("2000 TICK");
        assertTrue(hits(run(l), "PacketFlood") >= 1);
    }
    @Test void packetFloodNormalRateIsQuiet() {
        List<String> l = start();
        for (int i = 0; i < 20; i++) l.add((1000 + i * 50) + " PACKET");
        l.add("2000 TICK");
        assertEquals(0L, hits(run(l), "PacketFlood"));
    }
    @Test void packetFloodLagBurstIsNotJudged() {
        List<String> l = new ArrayList<>(List.of("PING 60 300"));
        for (int i = 0; i < 250; i++) l.add((1000 + i * 4) + " PACKET");
        l.add("2000 TICK");
        assertEquals(0L, hits(run(l), "PacketFlood"));
    }

    // ---- NoSwing ----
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
    @Test void noSwingLagIsNotJudged() {
        List<String> l = new ArrayList<>(List.of("PING 60 300",
                "1000 ATTACK", "1000 TICK", "1100 ATTACK", "1100 TICK", "1200 ATTACK", "1200 TICK"));
        assertEquals(0L, hits(run(l), "NoSwing"));
    }

    // ---- FastPlace ----
    @Test void fastPlaceFlagsTooShortGaps() {
        assertTrue(hits(run(start("1000 PLACE", "1100 PLACE", "1200 PLACE", "1300 PLACE", "1300 TICK")), "FastPlace") >= 1);
    }
    @Test void fastPlaceLegitGapsAreQuiet() {
        assertEquals(0L, hits(run(start("1000 PLACE", "1200 PLACE", "1400 PLACE", "1600 PLACE", "1600 TICK")), "FastPlace"));
    }
    @Test void fastPlaceLagIsNotJudged() {
        assertEquals(0L, hits(run(List.of("PING 60 300", "1000 PLACE", "1100 PLACE", "1200 PLACE", "1300 PLACE", "1300 TICK")), "FastPlace"));
    }
    @Test void fastPlaceThresholdIsConfigurable() {
        List<String> l = start("1000 PLACE", "1100 PLACE", "1200 PLACE", "1300 PLACE", "1300 TICK");
        assertEquals(0L, hits(ReplayRunner.run(l, Map.of("checks.FastPlace.min-gap-ms", 80.0)), "FastPlace"));
    }

    // ---- FastBreak ----
    @Test void fastBreakFlagsInstantChains() {
        assertTrue(hits(run(start("1000 BREAK", "1020 BREAK", "1040 BREAK", "1060 BREAK", "1060 TICK")), "FastBreak") >= 1);
    }
    @Test void fastBreakLegitGapsAreQuiet() {
        assertEquals(0L, hits(run(start("1000 BREAK", "1100 BREAK", "1200 BREAK", "1300 BREAK", "1300 TICK")), "FastBreak"));
    }

    // ---- FastBow ----
    @Test void fastBowFlagsEarlyRelease() {
        List<String> l = start("HOTBAR 0 BOW", "1000 USE", "1000 TICK", "1500 RELEASE", "1500 TICK");
        assertEquals(1L, hits(run(l), "FastBow"));
    }
    @Test void fastBowFullDrawIsQuiet() {
        List<String> l = start("HOTBAR 0 BOW", "1000 USE", "1000 TICK", "2200 RELEASE", "2200 TICK");
        assertEquals(0L, hits(run(l), "FastBow"));
    }
    @Test void fastBowLagIsNotJudged() {
        List<String> l = List.of("PING 60 300", "HOTBAR 0 BOW", "1000 USE", "1000 TICK", "1500 RELEASE", "1500 TICK");
        assertEquals(0L, hits(run(l), "FastBow"));
    }
    @Test void fastBowDrawTimeIsConfigurable() {
        List<String> l = start("HOTBAR 0 BOW", "1000 USE", "1000 TICK", "1500 RELEASE", "1500 TICK");
        assertEquals(0L, hits(ReplayRunner.run(l, Map.of("checks.FastBow.min-draw-ms", 400.0)), "FastBow"));
    }
    @Test void fastBowIgnoresNonBowItems() {
        List<String> l = start("HOTBAR 0 APPLE", "1000 USE", "1000 TICK", "1200 RELEASE", "1200 TICK");
        assertEquals(0L, hits(run(l), "FastBow"));
    }

    // ---- FastProjectile ----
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
    @Test void fastProjectileLagIsNotJudged() {
        List<String> l = List.of("PING 60 300", "1000 LAUNCH ENDER_PEARL", "1000 TICK", "1300 LAUNCH ENDER_PEARL", "1300 TICK",
                "1600 LAUNCH ENDER_PEARL", "1600 TICK", "1900 LAUNCH ENDER_PEARL", "1900 TICK");
        assertEquals(0L, hits(run(l), "FastProjectile"));
    }

    // ---- ChestStealer ----
    @Test void chestStealerFlagsRapidClicksAfterOpen() {
        List<String> l = start("1000 OPEN", "1000 TICK", "1010 CLICK", "1030 CLICK", "1050 CLICK",
                "1070 CLICK", "1090 CLICK", "1110 CLICK", "1200 TICK");
        assertEquals(1L, hits(run(l), "ChestStealer"));
    }
    @Test void chestStealerLegitPaceIsQuiet() {
        List<String> l = start("1000 OPEN", "1000 TICK", "1400 CLICK", "1800 CLICK", "2200 CLICK", "2600 CLICK", "3000 TICK");
        assertEquals(0L, hits(run(l), "ChestStealer"));
    }
    @Test void chestStealerLagIsNotJudged() {
        List<String> l = List.of("PING 60 300", "1000 OPEN", "1000 TICK", "1010 CLICK", "1030 CLICK", "1050 CLICK",
                "1070 CLICK", "1090 CLICK", "1110 CLICK", "1200 TICK");
        assertEquals(0L, hits(run(l), "ChestStealer"));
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
    @Test void actionInGuiLagIsNotJudged() {
        assertEquals(0L, hits(run(List.of("PING 60 300", "1000 OPEN", "1000 TICK", "1500 ATTACK", "1500 TICK")), "ActionInGui"));
    }

    // ---- AutoClickerMetronome ----
    @Test void metronomeFlagsIdenticalClickGaps() {
        List<String> l = start();
        long t = 1000;
        for (int i = 0; i < 90; i++) {
            l.add(t + " SWING"); l.add(t + " TICK");
            l.add((t + 50) + " TICK");
            t += 100;
        }
        assertTrue(hits(run(l), "AutoClickerMetronome") >= 1);
    }
    @Test void metronomeRandomHumanGapsAreQuiet() {
        Random rnd = new Random(7);
        List<String> l = start();
        long t = 1000;
        for (int i = 0; i < 90; i++) {
            int g = 1 + rnd.nextInt(3);
            l.add(t + " SWING"); l.add(t + " TICK");
            for (int k = 1; k < g; k++) l.add((t + 50L * k) + " TICK");
            t += 50L * g;
        }
        assertEquals(0L, hits(run(l), "AutoClickerMetronome"));
    }

    // ---- AutoClickerSustained ----
    @Test void sustainedFlagsHighRate() {
        List<String> l = start();
        for (int j = 0; j < 130; j++) {
            long t = 1000 + j * 50L;
            l.add(t + " SWING"); l.add(t + " SWING"); l.add(t + " TICK");
        }
        assertTrue(hits(run(l), "AutoClickerSustained") >= 1);
    }
    @Test void sustainedNormalRateIsQuiet() {
        List<String> l = start();
        for (int j = 0; j < 130; j++) {
            long t = 1000 + j * 50L;
            if (j % 3 == 0) l.add(t + " SWING");
            l.add(t + " TICK");
        }
        assertEquals(0L, hits(run(l), "AutoClickerSustained"));
    }
}
