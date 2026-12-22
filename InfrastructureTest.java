package com.aquamc.aquaguard;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 1 infrastructure: the data every new check depends on. */
class InfrastructureTest {

    @Test
    void eventLogCountsOnlyInsideWindow() {
        EventLog log = new EventLog(10);
        log.add(1000);
        log.add(1500);
        log.add(2600);
        assertEquals(3, log.countWithin(2600, 2000));   // 1000 is 1600 ms old, inside 2000
        assertEquals(1, log.countWithin(2600, 1000));   // only 2600 itself
    }

    @Test
    void eventLogIgnoresFutureEventsAndHonoursCap() {
        EventLog log = new EventLog(2);
        log.add(100);
        log.add(200);
        log.add(300);
        assertEquals(2, log.size());                    // oldest dropped
        assertEquals(0, log.countWithin(150, 1000));    // 200 and 300 are in the future relative to 150
    }

    @Test
    void movementHistoryKeepsNewestSamples() {
        MovementHistory h = new MovementHistory(3);
        for (int i = 0; i < 5; i++) h.add(new MovementHistory.Sample(i, i, 0, 0, true));
        assertEquals(3, h.size());
        assertEquals(4.0, h.ago(0).x(), 1e-9);          // newest
        assertEquals(2.0, h.ago(2).x(), 1e-9);          // oldest kept
        assertNull(h.ago(3));                            // older than the cap
    }

    @Test
    void velocityHistoryCountsRecentKnockback() {
        VelocityHistory v = new VelocityHistory(8);
        v.add(1000, 0.4, 0.3, 0);
        v.add(1900, 0.1, 0.3, 0);
        assertEquals(2, v.countWithin(2000, 1500));
        assertEquals(1, v.countWithin(2000, 500));
        assertEquals(0.1, v.newest().x(), 1e-9);
    }

    @Test
    void worldSnapshotDistinguishesNeighboursAndNegativeCoordinates() {
        long a = WorldSnapshot.key(-1, 64, 5);
        assertNotEquals(a, WorldSnapshot.key(-1, 64, 6));
        assertNotEquals(a, WorldSnapshot.key(0, 64, 5));
        assertNotEquals(WorldSnapshot.key(3, -64, 3), WorldSnapshot.key(3, 320, 3));

        WorldSnapshot w = new WorldSnapshot();
        w.put(-1, 63, 5, true);
        assertEquals(Boolean.TRUE, w.solid(-1, 63, 5));
        assertNull(w.solid(-1, 62, 5));                 // unsampled is unknown, never a guess
    }

    @Test
    void effectStateNoneHasNoEffects() {
        assertFalse(EffectState.NONE.hasSpeed());
        assertFalse(EffectState.NONE.hasLevitation());
        assertTrue(new EffectState(1, -1, -1, -1).hasSpeed());
    }

    @Test
    void playerFallDistanceAccumulatesWhileAirborneAndResetsOnGround() {
        PlayerData d = new PlayerData(UUID.randomUUID(), "Tester");
        d.onMove(1000, true, 0, 70, 0, true);
        d.onMove(1050, true, 0, 68, 0, false);
        d.onMove(1100, true, 0, 65.5, 0, false);
        assertEquals(4.5, d.endTick(1100).fallDistance(), 1e-9);

        // Landing happens inside the next tick: that tick still reports the fall carried in from the last tick.
        d.onMove(1150, true, 0, 70, 0, true);
        d.onMove(1200, true, 0, 69, 0, false);
        assertEquals(4.5, d.endTick(1200).fallDistance(), 1e-9);
        // The tick after that only sees the fall after landing.
        assertEquals(1.0, d.endTick(1250).fallDistance(), 1e-9);
        assertEquals(5, d.movement.size());
    }

    @Test
    void playerRecordsEventsThroughBukkitStyleLogs() {
        PlayerData d = new PlayerData(UUID.randomUUID(), "Tester");
        d.totemPops.add(5000);
        d.breaks.add(5000);
        d.breaks.add(5100);
        assertEquals(2, d.breaks.countWithin(5200, 1000));
        assertEquals(1, d.totemPops.countWithin(5200, 1000));
    }
}
