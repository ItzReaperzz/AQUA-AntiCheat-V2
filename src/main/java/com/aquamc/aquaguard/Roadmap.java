package com.aquamc.aquaguard;

import java.util.List;

/**
 * Every detection in the plan with its real status. A name may only be IMPLEMENTED or EXPERIMENTAL when
 * implementedBy points at a check that is actually registered in CheckManager (enforced by RoadmapTest).
 * NOT_FEASIBLE items are documented in docs/DETECTIONS.md and not shown as checks.
 */
public final class Roadmap {

    public record Entry(String name, String family, int phase, CheckStatus status, String implementedBy, String note) { }

    private Roadmap() { }

    private static Entry impl(String n, String fam, CheckStatus s, String by, String note) {
        return new Entry(n, fam, 0, s, by, note);
    }

    private static Entry pend(String n, String fam, int phase) {
        return new Entry(n, fam, phase, CheckStatus.PENDING, null, "");
    }

    private static Entry nf(String n, String note) {
        return new Entry(n, "Not feasible", 0, CheckStatus.NOT_FEASIBLE, null, note);
    }

    public static final List<Entry> ENTRIES = List.of(
            // ---- implemented (v0.2 carried into v0.3) ----
            impl("LungeSwap", "Spears", CheckStatus.IMPLEMENTED, "LungeSwap", "SwapMacro:LungeSwap, CORE"),
            impl("AutoPearlCatch", "Throw macros", CheckStatus.IMPLEMENTED, "NoSwingThrow", "ThrowMacro:NoSwingThrow, CORE"),
            impl("MaceSwap", "Mace", CheckStatus.EXPERIMENTAL, "MaceSwap", "no guide rule; alert-only by design"),

            // ---- Audit fixes (implemented, shadow by default) ----
            impl("TickStreamAnomaly", "Exploits", CheckStatus.EXPERIMENTAL, "TickStreamAnomaly", "tick markers outside +-10% of 20/s on the server clock; flags suppression and timers, which also disable tick checks"),

            // ---- Batch A (implemented, shadow by default) ----
            impl("InvalidPackets", "Exploits", CheckStatus.IMPLEMENTED, "InvalidPackets", "non-finite coordinates, pitch beyond +-90"),
            impl("PacketFlood", "Exploits", CheckStatus.EXPERIMENTAL, "PacketFlood", "lag-gated; server rate limits are the real protection"),
            impl("NoSwing", "Protocol", CheckStatus.EXPERIMENTAL, "NoSwing", "attack without arm swing in one tick; mods can hide swings"),
            impl("FastPlace", "Interaction", CheckStatus.EXPERIMENTAL, "FastPlace", "vanilla placement delay must be verified for 1.21.11"),
            impl("FastBreak", "Interaction", CheckStatus.EXPERIMENTAL, "FastBreak", "instant-break blocks can confound"),
            impl("FastBow", "Combat", CheckStatus.EXPERIMENTAL, "FastBow", "short weak shots are legitimate"),
            impl("FastProjectile", "Combat", CheckStatus.EXPERIMENTAL, "FastProjectile", "per-item cooldowns must be verified"),
            impl("ChestStealer", "Interaction", CheckStatus.EXPERIMENTAL, "ChestStealer", "fast sorting mods can confound"),
            impl("ActionInGui", "Inventory", CheckStatus.EXPERIMENTAL, "ActionInGui", "open/close packet delay covered by grace period"),
            impl("AutoClickerMetronome", "Clicks", CheckStatus.EXPERIMENTAL, "AutoClickerMetronome", "mining swings can look regular"),
            impl("AutoClickerSustained", "Clicks", CheckStatus.EXPERIMENTAL, "AutoClickerSustained", "mining swings count toward the rate"),

            // ---- Phase 2: protocol, exploits, deterministic ----
            pend("Protocol:DoubleInput", "Protocol", 2),
            pend("Protocol:StackedMoves", "Protocol", 2), pend("Protocol:PostOrder", "Protocol", 2),
            pend("BadPackets", "Exploits", 2),
            pend("DuplicatePackets", "Exploits", 2),
            pend("FastPlaceCrystal", "Advanced PvP", 2),
            pend("AutoTotem", "Combat automation", 2), pend("GroundSpoof", "Movement", 2), pend("NoFall", "Movement", 2),
            pend("ElytraFly (no elytra / ground start)", "Elytra", 2), // ---- Phase 3: movement engine and its checks ----
            pend("LongJump", "Movement", 3), pend("HighJump", "Movement", 3), pend("Step", "Movement", 3),
            pend("Spider", "Movement", 3), pend("Glide", "Movement", 3), pend("FastFall", "Movement", 3),
            pend("Speed", "Movement", 3), pend("Flight", "Movement", 3), pend("NoSlow", "Movement", 3),

            // ---- Phase 4: combat, macros, building ----
            pend("KillAura", "Combat", 4),
            pend("MultiAura", "Combat", 4), pend("HitSelect", "Combat", 4), pend("AimAssist", "Combat", 4),
            pend("RotationSpoof", "Combat", 4), pend("AutoSoup", "Combat automation", 4),
            pend("AutoHeal", "Combat automation", 4), pend("AutoInventory", "Combat automation", 4),
            pend("AutoArmor", "Combat automation", 4), pend("ReachInteract", "Interaction", 4), pend("Reach:Distance", "Reach", 4),
            pend("Reach:LookRay", "Reach", 4), pend("ElytraSpeed", "Elytra", 4), pend("AutoElytra", "Elytra", 4),
            pend("Scaffold", "Building", 4), pend("AntiKB", "Movement", 4),
            pend("HotkeyMacro", "Macros", 4), pend("InventoryMacro", "Macros", 4),
            pend("ComboMacro", "Macros", 4), pend("ShieldMacro:ReleaseHit", "Shield", 4), pend("ShieldMacro:AutoAxe", "Shield", 4),
            pend("SprintReset:PacketSprint", "Sprint", 4), pend("SprintReset:RoboticWTap", "Sprint", 4),
            pend("Aim:SnapAim", "Aim", 4), pend("Aim:PointLock", "Aim", 4), pend("Aim:InvalidRotation", "Aim", 4),
            pend("FakeLag:Blink", "Timers", 4), pend("Timer", "Timers", 4),

            // ---- Phase 5: crystal and anchor ----
            pend("AutoCrystal", "Advanced PvP", 5), pend("CrystalOptimizer", "Advanced PvP", 5),
            pend("AutoAnchor", "Advanced PvP", 5),

            // ---- Not feasible server-side (documented only) ----
            nf("HardwareMacro", "Mouse or hardware automation is indistinguishable from fast human input."),
            nf("ScreenReadingAim", "Needs client screen data the server never receives."),
            nf("ClientMemoryReading", "Needs client memory; no server signal exists."),
            nf("HumanlikeAimbot", "Mouse input imitating a human path cannot be separated from a human."),
            nf("AimAssistSmoothingVerdict", "Packets alone cannot prove smoothing; only leads are possible.")
    );
}
