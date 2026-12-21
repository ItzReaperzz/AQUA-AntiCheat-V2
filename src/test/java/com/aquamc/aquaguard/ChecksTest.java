package com.aquamc.aquaguard;

import com.aquamc.aquaguard.checks.LungeSwapCheck;
import com.aquamc.aquaguard.checks.MaceSwapCheck;
import com.aquamc.aquaguard.checks.NoSwingThrowCheck;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.aquamc.aquaguard.Action.Type.*;
import static org.junit.jupiter.api.Assertions.*;

/** Cheat patterns must flag; ordinary play (fast, but across ticks / with swings) must not. */
class ChecksTest {

    static final String[] HOTBAR = {"IRON_SPEAR", "DIAMOND_SWORD", "MACE", "ENDER_PEARL", "", "", "", "", ""};

    PlayerData player() { return new PlayerData(UUID.randomUUID(), "Tester"); }

    TickContext tick(int slotAtStart, double fall, Action... actions) {
        return new TickContext(List.of(actions), slotAtStart, fall, HOTBAR);
    }

    Thresholds thr(int low, int med, int high, long windowS) { return new Thresholds(windowS * 1000, low, med, high); }

    // ---------- LungeSwap ----------

    @Test
    void lungeJabThenSwapInSameTickFlags() {
        LungeSwapCheck check = new LungeSwapCheck(() -> thr(3, 5, 8, 60));
        PlayerData d = player();
        Finding last = null;
        for (int i = 0; i < 3; i++) {
            last = check.onTick(d, tick(0, 0, new Action(ATTACK, -1, 0), new Action(SLOT, 1, 0)), 1000L + i * 100, true);
        }
        assertNotNull(last);
        assertEquals(Severity.LOW, last.severity());
    }

    @Test
    void lungeSwapOnNextTickIsNormal() {
        LungeSwapCheck check = new LungeSwapCheck(() -> thr(3, 5, 8, 60));
        PlayerData d = player();
        for (int i = 0; i < 20; i++) {
            assertNull(check.onTick(d, tick(0, 0, new Action(ATTACK, -1, 0)), 1000L + i * 100, true));
            assertNull(check.onTick(d, tick(0, 0, new Action(SLOT, 1, 0)), 1050L + i * 100, true));
        }
    }

    @Test
    void lungeIgnoredWhenLagGateNotOk() {
        LungeSwapCheck check = new LungeSwapCheck(() -> thr(1, 2, 3, 60));
        assertNull(check.onTick(player(), tick(0, 0, new Action(ATTACK, -1, 0), new Action(SLOT, 1, 0)), 1000, false));
    }

    @Test
    void lungeSeverityEscalates() {
        LungeSwapCheck check = new LungeSwapCheck(() -> thr(3, 5, 8, 60));
        PlayerData d = player();
        Finding f = null;
        for (int i = 0; i < 8; i++) {
            f = check.onTick(d, tick(0, 0, new Action(ATTACK, -1, 0), new Action(SLOT, 1, 0)), 1000L + i * 100, true);
        }
        assertEquals(Severity.HIGH, f.severity());
    }

    // ---------- MaceSwap ----------

    @Test
    void maceSelectHitSwapAwayWhileFallingFlags() {
        MaceSwapCheck check = new MaceSwapCheck(() -> thr(2, 4, 6, 60));
        PlayerData d = player();
        Finding last = null;
        for (int i = 0; i < 2; i++) {
            last = check.onTick(d, tick(1, 3.0, new Action(SLOT, 2, 0), new Action(ATTACK, -1, 0), new Action(SLOT, 1, 0)), 1000L + i * 100, true);
        }
        assertNotNull(last);
    }

    @Test
    void maceNotFallingDoesNotFlag() {
        MaceSwapCheck check = new MaceSwapCheck(() -> thr(1, 2, 3, 60));
        assertNull(check.onTick(player(), tick(1, 0.2, new Action(SLOT, 2, 0), new Action(ATTACK, -1, 0), new Action(SLOT, 1, 0)), 1000, true));
    }

    @Test
    void maceAlreadyHeldDoesNotFlag() {
        MaceSwapCheck check = new MaceSwapCheck(() -> thr(1, 2, 3, 60));
        // mace was already selected from an earlier tick: hit then swap is ordinary
        assertNull(check.onTick(player(), tick(2, 3.0, new Action(ATTACK, -1, 0), new Action(SLOT, 1, 0)), 1000, true));
    }

    // ---------- NoSwingThrow ----------

    private List<Finding> throwOnce(NoSwingThrowCheck check, PlayerData d, long at, boolean swing, boolean launch) {
        d.noteThrowUse(at);
        List<Action> acts = swing
                ? List.of(new Action(USE_ITEM, 3, at), new Action(SWING, -1, at))
                : List.of(new Action(USE_ITEM, 3, at));
        check.onTick(d, new TickContext(acts, 3, 0, HOTBAR), at + 5, true);
        List<Finding> out = new java.util.ArrayList<>(check.afterTick(d, at + 5));
        if (launch) out.addAll(check.onLaunch(d, at + 10));
        return out;
    }

    @Test
    void silentPearlThrowsFlag() {
        NoSwingThrowCheck check = new NoSwingThrowCheck(() -> thr(3, 5, 8, 120));
        PlayerData d = player();
        List<Finding> last = List.of();
        for (int i = 0; i < 3; i++) last = throwOnce(check, d, 10_000L + i * 2000, false, true);
        assertEquals(1, last.size());
        assertEquals(Severity.LOW, last.get(0).severity());
    }

    @Test
    void normalSwungThrowsNeverFlag() {
        NoSwingThrowCheck check = new NoSwingThrowCheck(() -> thr(1, 2, 3, 120));
        PlayerData d = player();
        for (int i = 0; i < 10; i++) assertTrue(throwOnce(check, d, 10_000L + i * 2000, true, true).isEmpty());
    }

    @Test
    void cooldownRejectedUseWithoutLaunchNeverFlags() {
        NoSwingThrowCheck check = new NoSwingThrowCheck(() -> thr(1, 2, 3, 120));
        PlayerData d = player();
        for (int i = 0; i < 10; i++) assertTrue(throwOnce(check, d, 10_000L + i * 300, false, false).isEmpty());
    }

    @Test
    void cooldownClickThenRealThrowDoesNotFlag() {
        NoSwingThrowCheck check = new NoSwingThrowCheck(() -> thr(1, 2, 3, 120));
        PlayerData d = player();
        // unswung click during cooldown (no launch), then the real swung throw that launches
        assertTrue(throwOnce(check, d, 10_000, false, false).isEmpty());
        assertTrue(throwOnce(check, d, 10_060, true, true).isEmpty());
    }
}
