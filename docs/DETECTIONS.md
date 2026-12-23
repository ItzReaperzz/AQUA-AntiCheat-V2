# AquaGuard detections (v0.4)

Status is shown in `/aquaguard status`. **No check punishes.** Every check runs in **shadow** mode by default:
findings go to `flags.log` and `/aquaguard stats` counts them. Staff alerts need `mode: alert`.
Every check's thresholds and named parameters are in `config.yml` under `checks.<Name>`.

Status meanings: **IMPLEMENTED** = logic registered and unit-tested. **EXPERIMENTAL** = implemented, but a
known legitimate pattern can trigger it. **PENDING** = not built; no check exists, so nothing can fire.
**NOT_FEASIBLE** = cannot be identified from server data.

## Implemented

| Check | Status | Evidence | Known legitimate confounders | Lag handling |
|---|---|---|---|---|
| LungeSwap | IMPLEMENTED | Spear attack, then a different slot selected in the same client tick | Normal swap on the next tick is ignored | Lag-gated |
| AutoPearlCatch (NoSwingThrow) | IMPLEMENTED | Pearl or wind-charge use and a real launch, with no arm swing in that tick | Click rejected by cooldown launches nothing (ignored); click at cooldown end | Lag-gated |
| MaceSwap | EXPERIMENTAL | Falling 1.5+ blocks; mace selected, hit, swapped away in one tick | Mouse bindings and optimisers | Lag-gated |
| InvalidPackets | IMPLEMENTED | Non-finite position, pitch beyond ±90 | Only a broken client or translation layer | Not timing-based |
| PacketFlood | EXPERIMENTAL | More than `max-packets-per-second` packets in 1 s | None expected; limit is generous | Lag bursts are never judged |
| NoSwing | EXPERIMENTAL | Attack packet with no arm swing in the same client tick | Mods that hide the swing animation | Lag-gated |
| FastPlace | EXPERIMENTAL | Placements closer than `min-gap-ms` (150 ms, verify for 1.21.11) | Held right-click at the minimum delay | Lag-gated |
| FastBreak | EXPERIMENTAL | Completed breaks closer than `min-gap-ms` (40 ms) | Instant-break blocks | Lag-gated |
| FastBow | EXPERIMENTAL | Release earlier than `min-draw-ms` (900 ms, verify) after the bow was used | Deliberate weak short shots | Lag-gated |
| FastProjectile | EXPERIMENTAL | Same item type thrown sooner than `min-gap-ms` (800 ms, verify per item) | Two different items are judged separately | Lag-gated |
| ChestStealer | EXPERIMENTAL | At least `min-fast-gaps` click gaps under `min-gap-ms` in the first `window-ms` after opening | Fast item sorting mods | Lag-gated; one finding per session |
| ActionInGui | EXPERIMENTAL | Attack or item use while a container is open, after a grace period | Open/close packets arriving late (covered by grace period) | Lag-gated |
| AutoClickerMetronome | EXPERIMENTAL | At least 97% of 80 click gaps identical, measured in client ticks | Mining swings; very regular human rhythm | Client-tick based, not ping based |
| AutoClickerSustained | EXPERIMENTAL | More than 96 swings in 120 client ticks (6 s) | Mining swings count toward the rate | Client-tick based |

The v0.3 checks (LungeSwap, NoSwingThrow, MaceSwap) and their behaviour are unchanged except for default mode.

## Not yet implemented (PENDING, planned in later batches)
- **Batch A remainder:** DuplicatePackets, DoubleInput, PostOrder, StackedMoves, AutoTotem, FastTotem, AutoSoup,
  AutoHeal, AutoArmor, InventoryMove, click macros, inventory macros.
- **Batch B (movement engine):** Fly, Speed, Jesus, Phase, NoSlow, Timer, Blink, LongJump, HighJump, Step, Spider,
  Glide, FastFall, NoFall, GroundSpoof, ElytraFly, ElytraSpeed, AutoElytra.
- **Batch C (entity tracking):** KillAura, MultiAura, Reach, Hitbox, AimAssist, Aimbot, TriggerBot, Backtrack,
  Criticals, Velocity, AntiKnockback, AutoBlock, Rotation Spoof, HitSelect.
- **Batch D (building and advanced PvP):** Scaffold, AirPlace, Tower, AutoMace, AutoLunge, Silent pearl, Wind
  charge automation, SprintReset, JumpReset, AutoCrystal, CrystalOptimizer, AutoAnchor, FastPlaceCrystal.

## Not feasible from server data (documentation only)
- **Hardware macros and mouse-level automation:** indistinguishable from fast human input.
- **Screen-reading aimbots and client-memory ESP:** the server never receives that data.
- **Human-like aimbots:** input that imitates a human path cannot be separated from a human.
- **AimAssist smoothing as a verdict:** packets can only suggest it.

## Rules for every check
1. Pure logic with no Bukkit or PacketEvents inside the check class.
2. Evidence and confounders documented here and in the Javadoc.
3. Thresholds and parameters configurable under `checks.<Name>`.
4. Starts in shadow mode and never punishes.
5. Unit tests: cheat trace flags, legit trace is quiet, lag trace is not judged, and a config override changes the result.
6. Listed in `Roadmap.java` with its real status. `ConfigTest` fails if a status claims a check that is not registered.

## Honest limits
- All thresholds marked "verify" are starting values from vanilla knowledge, not measured on 1.21.11 yet.
- Tests use synthetic traces. Real recordings are needed before any check leaves shadow mode.
- The Bukkit and PacketEvents glue is not compiled in the sandbox; it is verified by the GitHub Actions build.
