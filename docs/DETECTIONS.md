# AquaGuard detections (v0.3)

Status is shown in `/aquaguard status`. **No check is punishable.** Every check runs in **shadow** mode
by default: findings go to `flags.log` and `/aquaguard stats` counts them. Alerts need `mode: alert`.

## Implemented (running)

### LungeSwap · IMPLEMENTED · SwapMacro:LungeSwap (CORE)
- **Evidence:** a spear jab (attack while a spear is in the held slot at the start of the client tick) followed by a
  different hotbar slot selected before the same tick-end marker.
- **Legit confounders:** a normal swap happens on the next tick, which the check ignores. Protocol translation and
  mods can merge ticks.
- **Lag:** skipped unless the player's connection and the server pass the lag gate. Tick markers must be trusted.
- **Thresholds:** 3 / 5 / 8 counted events in 60 s → LOW / MEDIUM / HIGH.

### AutoPearlCatch (NoSwingThrow) · IMPLEMENTED · ThrowMacro:NoSwingThrow (CORE)
- **Evidence:** a pearl or wind charge use packet, a real projectile launch event matched to that use, and no
  arm-swing packet in the same client tick.
- **Legit confounders:** a click rejected by the item cooldown launches nothing, so it is ignored. A player clicking
  exactly as the cooldown ends can look silent. Swing-suppressing mods can cause it.
- **Thresholds:** 3 / 5 / 8 counted throws in 120 s.

### MaceSwap · EXPERIMENTAL · no guide rule
- **Evidence:** falling at least 1.5 blocks, the mace selected, used to attack, then a different slot, all in one tick.
- **Legit confounders:** mouse bindings and optimisers can send the same packets. This is why it is alert-only and
  experimental. It never punishes.
- **Thresholds:** 2 / 4 / 6 counted events in 60 s.

## Infrastructure (Phase 1, used by future checks)
Movement history, server knockback history, effect amplifiers (speed, jump boost, levitation, slow falling),
a main-thread block snapshot around each player (unknown blocks are never guessed), placement, break,
container-open, container-click and totem-pop event logs, and the lag gate.

## Pending (not built; no check class exists, so nothing can fire)
Listed by phase in `/aquaguard status` and in `Roadmap.java`. Highlights:
- **Phase 2 (deterministic):** InvalidPackets, BadPackets subset, PacketFlood (extreme only), FastPlace, FastBow,
  FastProjectile, AutoTotem, ActionInGui, GroundSpoof/NoFall (clear cases), ChestStealer, Protocol:NoSwing and others.
- **Phase 3 (movement engine first):** LongJump, HighJump, Step, Spider, Glide, FastFall, Speed, Flight, NoSlow.
- **Phase 4:** **KillAura**, **Scaffold**, MultiAura, AutoSoup, AutoHeal, AutoInventory, AutoArmor, FastBreak,
  ReachInteract, HitSelect, AimAssist, RotationSpoof, Elytra checks, macro families.
- **Phase 5:** AutoCrystal, CrystalOptimizer, AutoAnchor.

## Not feasible server-side (documentation only, never shown as checks)
- **HardwareMacro:** mouse or hardware automation is indistinguishable from fast human input.
- **ScreenReadingAim:** needs screen data the server never receives.
- **ClientMemoryReading:** needs client memory; no server signal exists.
- **HumanlikeAimbot:** mouse input that imitates a human path cannot be separated from a human.
- **AimAssistSmoothingVerdict:** packets alone can only suggest smoothing, never prove it.

## Rules for every check
1. Pure logic, no Bukkit or PacketEvents inside the check class.
2. Evidence and confounders documented here and in its Javadoc.
3. Thresholds configurable under `checks.<Name>.*`.
4. Starts in shadow mode.
5. Unit tests: a cheat trace flags, a legit trace stays quiet, a lag trace is suppressed.
6. Listed in `Roadmap.java` with its real status (enforced by `ConfigTest.roadmapHasNoFakeChecks`).
