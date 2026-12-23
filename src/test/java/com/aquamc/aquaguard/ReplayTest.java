package com.aquamc.aquaguard;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Recorded or synthetic traces through the real pipeline. Cheat traces must produce findings; legit traces
 * and lag-spike traces must not. Everything runs in default (shadow) mode, so no alerts are sent.
 */
class ReplayTest {

    static List<String> load(String name) throws IOException {
        try (InputStream in = ReplayTest.class.getResourceAsStream("/traces/" + name)) {
            if (in == null) throw new IllegalStateException("missing trace " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }

    static List<ReplayRunner.Hit> hitsFor(List<ReplayRunner.Hit> all, String check) {
        return all.stream().filter(h -> h.check().equals(check)).toList();
    }

    @Test
    void lungeCheatFlagsEscalatingWithCount() throws Exception {
        List<ReplayRunner.Hit> hits = ReplayRunner.run(load("lunge_cheat.trace"));
        List<ReplayRunner.Hit> lunge = hitsFor(hits, "LungeSwap");
        assertEquals(3, lunge.size());                  // findings at jabs 3, 4 and 5
        assertEquals(Severity.LOW, lunge.get(0).severity());
        assertEquals(Severity.MEDIUM, lunge.get(2).severity());
    }

    @Test
    void lungeLegitNextTickSwapsNeverFlag() throws Exception {
        assertTrue(hitsFor(ReplayRunner.run(load("lunge_legit.trace")), "LungeSwap").isEmpty());
    }

    @Test
    void highPingNoLongerSilencesTickBasedLunge() throws Exception {
        // Audit fix: the client controls its ping, so a 300 ms spread must not switch tick checks off.
        List<ReplayRunner.Hit> lunge = hitsFor(ReplayRunner.run(load("lunge_laggy.trace")), "LungeSwap");
        assertEquals(1, lunge.size());                  // LOW fires on the third cycle
        assertTrue(lunge.stream().allMatch(ReplayRunner.Hit::eligible));
    }

    @Test
    void silentPearlThrowsFlagAtThreshold() throws Exception {
        List<ReplayRunner.Hit> pearl = hitsFor(ReplayRunner.run(load("pearl_silent.trace")), "NoSwingThrow");
        assertEquals(1, pearl.size());
        assertEquals(Severity.LOW, pearl.get(0).severity());
    }

    @Test
    void swungPearlThrowsNeverFlag() throws Exception {
        assertTrue(hitsFor(ReplayRunner.run(load("pearl_swung.trace")), "NoSwingThrow").isEmpty());
    }

    @Test
    void maceCheatFlagsWhileFalling() throws Exception {
        List<ReplayRunner.Hit> mace = hitsFor(ReplayRunner.run(load("mace_cheat.trace")), "MaceSwap");
        assertEquals(3, mace.size());                   // findings at cycles 2, 3 and 4
        assertEquals(Severity.MEDIUM, mace.get(2).severity());
    }

    @Test
    void maceGroundSwapsNeverFlag() throws Exception {
        assertTrue(hitsFor(ReplayRunner.run(load("mace_legit.trace")), "MaceSwap").isEmpty());
    }
}
