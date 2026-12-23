package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.Check;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Tests for the audit fixes: bypass simulations, timing, lag handling, mining, bounded logging. */
class FixesTest {

    static long count(List<ReplayRunner.Hit> hs, String check) {
        return hs.stream().filter(h -> h.check().equals(check)).count();
    }

    static long eligible(List<ReplayRunner.Hit> hs, String check) {
        return hs.stream().filter(h -> h.check().equals(check) && h.eligible()).count();
    }

    static List<String> lungeCycles(long from, int n) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            long t = from + i * 200L;
            l.add(t + " ATTACK"); l.add(t + " SLOT 1"); l.add((t + 50) + " SLOT 0");
        }
        return l;
    }

    static List<String> withHeader(List<String> body, String... header) {
        List<String> l = new ArrayList<>(List.of(header));
        l.addAll(body);
        return l;
    }

    static final String[] LUNGE_HEADER = {"PING 60 4", "HOTBAR 0 IRON_SPEAR", "HOTBAR 1 DIAMOND_SWORD"};

    /** Collects findings from direct pipeline calls. */
    static final class Collect implements FindingSink {
        final List<String> names = new ArrayList<>();
        final List<Finding> findings = new ArrayList<>();
        @Override public void onFinding(Check c, PlayerData d, Finding f) { names.add(c.name()); findings.add(f); }
    }

    // ================= BYPASS 1: tick-marker suppression =================

    @Test void suppressedMarkersRaiseAnomalyFinding() {
        List<String> body = new ArrayList<>(lungeCycles(1000, 5));
        body.add("9000 PACKET");
        List<String> l = withHeader(body, "SUPPRESS", LUNGE_HEADER[0], LUNGE_HEADER[1], LUNGE_HEADER[2]);
        assertTrue(count(ReplayRunner.run(l), "TickStreamAnomaly") >= 1,
                "suppressing tick markers must now produce a finding");
    }

    @Test void suppressionStillBlindsTickChecksByDesign() {
        // Documented limit: with no tick boundaries, tick checks cannot judge the stream. The anomaly is the signal.
        List<String> body = new ArrayList<>(lungeCycles(1000, 5));
        body.add("9000 PACKET");
        List<String> l = withHeader(body, "SUPPRESS", LUNGE_HEADER[0], LUNGE_HEADER[1], LUNGE_HEADER[2]);
        assertEquals(0L, count(ReplayRunner.run(l), "LungeSwap"));
    }

    @Test void normalMarkersNeverRaiseAnomaly() {
        List<String> body = new ArrayList<>(lungeCycles(1000, 5));
        body.add("9000 PACKET");
        assertEquals(0L, count(ReplayRunner.run(withHeader(body, LUNGE_HEADER)), "TickStreamAnomaly"));
    }

    @Test void suppressionDetectionNeedsPersistence() {
        // Only a short suppression (about 1.5 s, less than one full window) must not flag.
        List<String> l = withHeader(List.of("1500 PACKET"), "SUPPRESS", "PING 60 4");
        assertEquals(0L, count(ReplayRunner.run(l), "TickStreamAnomaly"));
    }

    @Test void oldClientsAreNotJudgedAsAnomalous() {
        Collect c = new Collect();
        CheckManager cm = new CheckManager(new TestConfig(Map.of()), new ArrayList<>());
        Pipeline p = new Pipeline(cm, c);
        LagGate g = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.randomUUID(), "Old");
        d.modern = false;
        for (long t = 0; t <= 10000; t += 100) p.heartbeat(d, t, g);
        assertFalse(c.names.contains("TickStreamAnomaly"));
    }

    // ================= BYPASS 2: timer through tick-trust validation =================

    @Test void timerAt125PercentRaisesAnomaly() {
        List<String> body = new ArrayList<>(lungeCycles(1000, 5));
        body.add("9000 PACKET");
        List<String> l = withHeader(body, "CLIENTSTEP 40", LUNGE_HEADER[0], LUNGE_HEADER[1], LUNGE_HEADER[2]);
        assertTrue(count(ReplayRunner.run(l), "TickStreamAnomaly") >= 1, "a 1.25x timer must be flagged");
    }

    @Test void timerAt125PercentAlsoBlindsTickChecksByDesign() {
        List<String> body = new ArrayList<>(lungeCycles(1000, 5));
        body.add("9000 PACKET");
        List<String> l = withHeader(body, "CLIENTSTEP 40", LUNGE_HEADER[0], LUNGE_HEADER[1], LUNGE_HEADER[2]);
        assertEquals(0L, count(ReplayRunner.run(l), "LungeSwap"), "known blind spot while the stream is out of range");
    }

    @Test void smallTimerWithin10PercentDoesNotBlindTickChecks() {
        // 48 ms markers = about 1.04x: inside the tolerance, so the tick checks keep working.
        List<String> body = new ArrayList<>(lungeCycles(1000, 5));
        body.add("9000 PACKET");
        List<String> l = withHeader(body, "CLIENTSTEP 48", LUNGE_HEADER[0], LUNGE_HEADER[1], LUNGE_HEADER[2]);
        List<ReplayRunner.Hit> hits = ReplayRunner.run(l);
        assertEquals(0L, count(hits, "TickStreamAnomaly"));
        assertTrue(count(hits, "LungeSwap") >= 1);
    }

    @Test void stallOfTwoSecondsIsNotMistakenForTimer() {
        Collect c = new Collect();
        CheckManager cm = new CheckManager(new TestConfig(Map.of()), new ArrayList<>());
        Pipeline p = new Pipeline(cm, c);
        LagGate g = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.randomUUID(), "Stall");
        d.modern = true;
        // markers every 50 ms, except a 2.5 s stall between 5000 and 7500 ms
        for (long t = 0; t <= 10000; t += 50) {
            if (t < 5000 || t >= 7500) p.tickEnd(d, t, g);
            if (t % 100 == 0) p.heartbeat(d, t, g);
        }
        assertFalse(c.names.contains("TickStreamAnomaly"), "two bad windows must not reach the 3-window persistence");
    }

    @Test void burstyDeliveryWithNormalCountIsNotAnomalous() {
        Collect c = new Collect();
        CheckManager cm = new CheckManager(new TestConfig(Map.of()), new ArrayList<>());
        Pipeline p = new Pipeline(cm, c);
        LagGate g = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.randomUUID(), "Bursty");
        d.modern = true;
        // ten markers arrive together every 500 ms: average 20/s, count per 2 s window stays 40
        for (long t = 0; t <= 20000; t += 100) {
            if (t % 500 == 0) for (int k = 0; k < 10; k++) p.tickEnd(d, t, g);
            p.heartbeat(d, t, g);
        }
        assertFalse(c.names.contains("TickStreamAnomaly"));
    }

    @Test void tickTrustRequiresAValidatedWindow() {
        PlayerData d = new PlayerData(UUID.randomUUID(), "Fresh");
        d.modern = true;
        assertFalse(d.tickTrusted(), "no heartbeat window has validated the stream yet");
        d.setStreamOk(true);
        assertTrue(d.tickTrusted());
        d.modern = false;
        assertFalse(d.tickTrusted(), "old clients never get tick checks");
    }

    // ================= BYPASS 3: lag gate via client ping =================

    @Test void highPingDoesNotDisableTickChecks() {
        Collect c = new Collect();
        CheckManager cm = new CheckManager(new TestConfig(Map.of()), new ArrayList<>());
        Pipeline p = new Pipeline(cm, c);
        LagGate g = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        PlayerData d = new PlayerData(UUID.randomUUID(), "Ping");
        d.modern = true;
        d.addPing(60);
        d.addPing(60);
        for (long t = 0; t <= 2500; t += 50) {                          // normal markers at 20/s
            p.tickEnd(d, t, g);
            if (t % 100 == 0) p.heartbeat(d, t, g);
        }
        assertTrue(Pipeline.ok(d, g));
        d.addPing(300);
        d.addPing(600);                                                 // client now reports huge ping
        assertTrue(Pipeline.ok(d, g), "client-controlled ping must not switch tick checks off");
    }

    @Test void lagSpikeCheatIsLoggedNotSilenced() {
        List<String> l = List.of("PING 60 300", "HOTBAR 0 IRON_SPEAR", "HOTBAR 1 DIAMOND_SWORD");
        List<String> body = new ArrayList<>(l);
        body.addAll(lungeCycles(1000, 5));
        List<ReplayRunner.Hit> hits = ReplayRunner.run(body);
        assertEquals(3L, count(hits, "LungeSwap"), "findings still produced under a 300 ms spread (LOW at 3, MEDIUM at 5)");
        assertEquals(3L, eligible(hits, "LungeSwap"), "tick checks are not lag-sensitive, so they still alert");
    }

    @Test void lagSuspectFindingsDoNotInflateNormalSeverity() {
        // Three lagged FastPlace violations, then a clean connection with three more violations.
        // If lagged evidence leaked into the normal counter, the first clean violation would already be LOW.
        List<String> l = new ArrayList<>();
        l.add("PING 60 4");
        l.add("PING 60 300");
        l.add("1000 PLACE"); l.add("1100 PLACE"); l.add("1200 PLACE"); l.add("1300 PLACE");
        l.add("1400 TICK");                              // judge the lagged evidence before the connection recovers
        for (int i = 0; i < 4; i++) l.add("PING 60 4");
        l.add("5000 PLACE"); l.add("5100 PLACE"); l.add("5200 PLACE"); l.add("5300 PLACE");
        l.add("5400 TICK");                              // a later tick judges the last gap
        List<ReplayRunner.Hit> hits = ReplayRunner.run(l);
        assertEquals(1L, eligible(hits, "FastPlace"), "only the third clean violation may alert");
        assertEquals(2L, count(hits, "FastPlace"), "one lagged LOW and one clean LOW");
    }

    // ================= AutoClicker: mining swings are not attacks =================

    @Test void miningSwingsDoNotTriggerClickerChecks() {
        List<String> l = new ArrayList<>(List.of("PING 60 4"));
        long t = 1000;
        for (int i = 0; i < 120; i++) {
            l.add(t + " SWING"); l.add(t + " SWING"); l.add(t + " TICK");
            l.add((t + 50) + " TICK");
            t += 100;
        }
        List<ReplayRunner.Hit> hits = ReplayRunner.run(l);
        assertEquals(0L, count(hits, "AutoClickerMetronome"));
        assertEquals(0L, count(hits, "AutoClickerSustained"));
    }

    @Test void entityAttacksStillTriggerClickerChecks() {
        List<String> l = new ArrayList<>(List.of("PING 60 4"));
        long t = 1000;
        for (int i = 0; i < 120; i++) {
            l.add(t + " ATTACK"); l.add(t + " TICK");
            l.add((t + 50) + " TICK");
            t += 100;
        }
        List<ReplayRunner.Hit> hits = ReplayRunner.run(l);
        assertTrue(count(hits, "AutoClickerMetronome") >= 1);
    }

    // ================= timing: server ticks, margins, bunching =================

    @Test void oneTickSpacingIsFlaggedForPlacement() {
        assertTrue(count(ReplayRunner.run(List.of("PING 60 4", "1000 PLACE", "1050 PLACE", "1100 PLACE", "1150 PLACE", "1150 TICK")),
                "FastPlace") >= 1);
    }

    @Test void sameServerTickBunchingProducesNoPlacementEvidence() {
        List<String> l = List.of("PING 60 4", "1000 PLACE", "1005 PLACE", "1010 PLACE", "1015 PLACE", "1015 TICK");
        assertEquals(0L, count(ReplayRunner.run(l), "FastPlace"));
    }

    @Test void fastBreakLoneSameTickPairIsNotEvidence() {
        assertEquals(0L, count(ReplayRunner.run(List.of("PING 60 4", "1000 BREAK", "1010 BREAK", "1200 TICK")), "FastBreak"));
    }

    @Test void fastBreakRunOfThreeSameTickIsEvidence() {
        List<String> l = List.of("PING 60 4",
                "1000 BREAK", "1005 BREAK", "1010 BREAK",
                "1200 BREAK", "1205 BREAK", "1210 BREAK",
                "1400 BREAK", "1405 BREAK", "1410 BREAK", "1500 TICK");
        assertTrue(count(ReplayRunner.run(l), "FastBreak") >= 1);
    }

    // ================= AsyncLog and FlagFileSink (bounded, batched, rotating) =================

    static final class Recording implements AsyncLog.Sink {
        final List<String> lines = Collections.synchronizedList(new ArrayList<>());
        int calls;
        @Override public void write(List<String> l) { calls++; lines.addAll(l); }
    }

    @Test void asyncLogDropsWhenFullAndNeverBlocks() {
        Recording r = new Recording();
        AsyncLog log = new AsyncLog(r, 5, e -> { });
        int accepted = 0;
        for (int i = 0; i < 100000; i++) if (log.offer("line " + i)) accepted++;
        assertEquals(5, accepted);
        assertEquals(99995L, log.dropped());
        log.drainNow();
        assertEquals(5, r.lines.size());
        assertEquals("line 0", r.lines.get(0));
    }

    @Test void asyncLogWritesInBatches() {
        Recording r = new Recording();
        AsyncLog log = new AsyncLog(r, 2000, e -> { });
        for (int i = 0; i < 1200; i++) log.offer("x" + i);
        log.drainNow();
        assertEquals(1200, r.lines.size());
        assertEquals(3, r.calls, "1200 lines in batches of 500 = 3 writes, not 1200");
    }

    @Test void asyncLogCountsSinkErrorsWithoutThrowing() {
        AsyncLog.Sink broken = lines -> { throw new IOException("disk full"); };
        List<String> errors = new ArrayList<>();
        AsyncLog log = new AsyncLog(broken, 10, errors::add);
        log.offer("a");
        log.drainNow();
        assertEquals(1L, log.errors());
        assertEquals(1, errors.size());
    }

    @Test void asyncLogWorkerThreadFlushesOnStop() throws Exception {
        Recording r = new Recording();
        AsyncLog log = new AsyncLog(r, 10000, e -> { });
        log.start();
        for (int i = 0; i < 1000; i++) log.offer("t" + i);
        log.stop();
        assertEquals(1000, r.lines.size());
    }

    @Test void flagFileSinkRotatesAndKeepsBoundedCopies() throws IOException {
        Path dir = Files.createTempDirectory("aq-rot");
        FlagFileSink sink = new FlagFileSink(dir.toFile(), "flags.log", 200, 2);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 60; i++) lines.add(String.format("line-%03d-xxxxxxxxxxxxxx", i));
        sink.write(lines);
        sink.close();
        assertTrue(new File(dir.toFile(), "flags.log").exists());
        assertTrue(new File(dir.toFile(), "flags.log.1").exists());
        assertTrue(new File(dir.toFile(), "flags.log.2").exists());
        assertFalse(new File(dir.toFile(), "flags.log.3").exists(), "only 2 rotated copies may exist");
    }

    @Test void flagFileSinkAppendsAcrossReopen() throws IOException {
        Path dir = Files.createTempDirectory("aq-app");
        FlagFileSink a = new FlagFileSink(dir.toFile(), "flags.log", 1_000_000, 3);
        a.write(List.of("first"));
        a.close();
        FlagFileSink b = new FlagFileSink(dir.toFile(), "flags.log", 1_000_000, 3);
        b.write(List.of("second"));
        b.close();
        List<String> content = Files.readAllLines(dir.resolve("flags.log"));
        assertEquals(List.of("first", "second"), content);
    }

    @Test void flagFileSinkWritesUtf8() throws IOException {
        Path dir = Files.createTempDirectory("aq-utf");
        FlagFileSink s = new FlagFileSink(dir.toFile(), "flags.log", 1_000_000, 1);
        s.write(List.of("Ñandú ✓"));
        s.close();
        assertEquals("Ñandú ✓", Files.readAllLines(dir.resolve("flags.log")).get(0));
    }

    // ================= AlertPolicy and LagGate =================

    @Test void alertPolicyNeedsAlertModeAndNoLagSuspicion() {
        CheckSettings alert = new CheckSettings("X", true, CheckSettings.Mode.ALERT, new Thresholds(60000, 1, 2, 3));
        CheckSettings shadow = new CheckSettings("X", true, CheckSettings.Mode.SHADOW, new Thresholds(60000, 1, 2, 3));
        Finding clean = new Finding(Severity.LOW, "x", false);
        Finding lagged = new Finding(Severity.LOW, "x", true);
        assertTrue(AlertPolicy.eligibleForAlert(clean, alert));
        assertFalse(AlertPolicy.eligibleForAlert(lagged, alert));
        assertFalse(AlertPolicy.eligibleForAlert(clean, shadow));
        assertFalse(AlertPolicy.eligibleForAlert(clean, null));
    }

    @Test void serverHealthIsIndependentOfClientPing() {
        LagGate g = new LagGate(new LagGate.Limits(250, 100, 18.5, 40));
        g.updateServer(20.0, 45.0);                   // MSPT above 40
        assertFalse(g.serverHealthy());
        g.updateServer(20.0, 12.0);
        assertTrue(g.serverHealthy());
    }
}
