package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Per-check configuration, shadow defaults, lag gate, pipeline trust and the roadmap honesty rules. */
class ConfigTest {

    @Test
    void everyImplementedCheckDefaultsToShadowAndEnabled() {
        List<String> warnings = new ArrayList<>();
        CheckManager cm = new CheckManager(new TestConfig(Map.of()), warnings);
        assertTrue(warnings.isEmpty());
        for (Check c : cm.all()) {
            CheckSettings s = cm.settings(c.name());
            assertTrue(s.enabled(), c.name());
            assertEquals(CheckSettings.Mode.SHADOW, s.mode(), c.name());
            assertFalse(s.alerts(), c.name());
        }
    }

    @Test
    void alertModeIsHonouredPerCheckAndDoesNotAffectOthers() {
        List<String> warnings = new ArrayList<>();
        CheckManager cm = new CheckManager(new TestConfig(Map.of("checks.LungeSwap.mode", "alert")), warnings);
        assertTrue(cm.settings("LungeSwap").alerts());
        assertFalse(cm.settings("NoSwingThrow").alerts());
    }

    @Test
    void unknownModeFallsBackToShadowWithWarning() {
        List<String> warnings = new ArrayList<>();
        CheckManager cm = new CheckManager(new TestConfig(Map.of("checks.LungeSwap.mode", "punish")), warnings);
        assertEquals(CheckSettings.Mode.SHADOW, cm.settings("LungeSwap").mode());
        assertEquals(1, warnings.size());
    }

    @Test
    void invalidThresholdOrderUsesDefaultsWithWarning() {
        List<String> warnings = new ArrayList<>();
        Map<String, Object> cfg = Map.of("checks.LungeSwap.low", 9, "checks.LungeSwap.medium", 5, "checks.LungeSwap.high", 8);
        CheckManager cm = new CheckManager(new TestConfig(cfg), warnings);
        Thresholds t = cm.settings("LungeSwap").thresholds();
        assertEquals(3, t.low());
        assertEquals(5, t.medium());
        assertEquals(8, t.high());
        assertEquals(1, warnings.size());
    }

    @Test
    void reloadAppliesNewThresholdsToRunningChecks() {
        List<String> warnings = new ArrayList<>();
        Map<String, Object> cfg = new java.util.HashMap<>();
        CheckManager cm = new CheckManager(new TestConfig(cfg), warnings);
        assertEquals(3, cm.settings("LungeSwap").thresholds().low());
        cfg.put("checks.LungeSwap.low", 2);
        cm.reload(new TestConfig(cfg), warnings);
        assertEquals(2, cm.settings("LungeSwap").thresholds().low());
    }

    @Test
    void disabledCheckIsSkipped() {
        List<String> warnings = new ArrayList<>();
        CheckManager cm = new CheckManager(new TestConfig(Map.of("checks.MaceSwap.enabled", false)), warnings);
        assertFalse(cm.settings("MaceSwap").enabled());
        assertTrue(cm.settings("LungeSwap").enabled());
    }

    @Test
    void lagGateRejectsSingleSampleSpikeAndStallAndJitter() {
        LagGate gate = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.randomUUID(), "Tester");
        gate.updateServer(20.0, 10.0);
        assertFalse(gate.ok(d));                        // no samples yet

        d.addPing(60);
        d.addPing(70);
        assertTrue(gate.ok(d));

        d.addPing(300);                                  // ping above 250
        assertFalse(gate.ok(d));

        PlayerData jittery = new PlayerData(UUID.randomUUID(), "Jittery");
        jittery.addPing(40);
        jittery.addPing(180);                            // spread 140 > 100
        assertFalse(gate.ok(jittery));

        gate.updateServer(17.0, 10.0);                   // server below 18.5 TPS
        PlayerData fine = new PlayerData(UUID.randomUUID(), "Fine");
        fine.addPing(60);
        fine.addPing(65);
        assertFalse(gate.ok(fine));
    }

    @Test
    void pipelineTrustNeedsModernClientAndNoBypass() {
        LagGate gate = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.randomUUID(), "Tester");
        d.addPing(60);
        d.addPing(62);
        assertFalse(Pipeline.ok(d, gate));              // untrusted: no tick markers yet
        d.modern = true;
        d.bypass = true;
        assertFalse(Pipeline.ok(d, gate));              // bypass permission never gets checked
    }

    @Test
    void roadmapHasNoFakeChecks() {
        List<String> warnings = new ArrayList<>();
        CheckManager cm = new CheckManager(new TestConfig(Map.of()), warnings);
        Set<String> implemented = cm.all().stream().map(Check::name).collect(Collectors.toSet());

        Set<String> names = new java.util.HashSet<>();
        for (Roadmap.Entry e : Roadmap.ENTRIES) {
            assertTrue(names.add(e.name()), "duplicate roadmap name " + e.name());
            switch (e.status()) {
                case IMPLEMENTED, EXPERIMENTAL -> {
                    assertNotNull(e.implementedBy(), e.name());
                    assertTrue(implemented.contains(e.implementedBy()),
                            e.name() + " claims " + e.implementedBy() + " but no such check is registered");
                }
                case PENDING, NOT_FEASIBLE -> {
                    assertNull(e.implementedBy(), e.name());
                    assertFalse(implemented.contains(e.name()), e.name() + " is pending but a check exists");
                }
            }
        }
    }

    @Test
    void everyImplementedCheckHasARoadmapEntry() {
        List<String> warnings = new ArrayList<>();
        CheckManager cm = new CheckManager(new TestConfig(Map.of()), warnings);
        for (Check c : cm.all()) {
            boolean listed = Roadmap.ENTRIES.stream().anyMatch(e -> c.name().equals(e.implementedBy()));
            assertTrue(listed, c.name() + " is running but missing from the roadmap");
        }
    }

    @Test
    void killAuraAndScaffoldAreExplicitlyPendingNotSilentlyMissing() {
        for (String n : new String[]{"KillAura", "Scaffold", "AutoCrystal", "AutoAnchor", "CrystalOptimizer"}) {
            Roadmap.Entry e = Roadmap.ENTRIES.stream().filter(x -> x.name().equals(n)).findFirst().orElseThrow();
            assertEquals(CheckStatus.PENDING, e.status(), n);
        }
        Roadmap.Entry pearl = Roadmap.ENTRIES.stream().filter(x -> x.name().equals("AutoPearlCatch")).findFirst().orElseThrow();
        assertEquals("NoSwingThrow", pearl.implementedBy());
    }

    @Test
    void uuidsUsedInTestsAreStable() {
        assertEquals(UUID.nameUUIDFromBytes("replay".getBytes()), UUID.nameUUIDFromBytes("replay".getBytes()));
    }
}
