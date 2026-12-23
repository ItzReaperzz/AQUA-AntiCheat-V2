# AquaGuard v0.3

Anticheat plugin for **Paper / Leaf 1.21.11**, built on PacketEvents.

## What's new in v0.3
- **Phase 0:** every packet is guarded (errors are counted, not thrown into Netty); flags.log rotates; CI fails when tests fail; the usage text is complete.
- **Phase 1 infrastructure:** movement history, knockback history, effect state, block snapshot, placement/break/container/totem event logs.
- **Pure detection core:** the pipeline, checks and config have no Bukkit dependency, so they are unit-tested with recorded traces (`src/test/resources/traces`).
- **Per-check config** under `checks.<Name>`, shadow mode by default, and `/aquaguard stats` for shadow counts.
- **Status split:** `/aquaguard status` lists implemented, experimental and pending checks separately. See `docs/DETECTIONS.md`.
- **No automatic punishments.** The punishment setting from v0.2 was removed.

## Earlier: what's new in v0.2
- **Client tick tracker:** actions are grouped by the client's own tick-end marker (modern Java clients, 1.21.2+).
  Two actions inside one tick are strong evidence; two packets arriving close together are not.
  Checks only run when the tick markers arrive at ~20/s.
- **Lag gate:** checks are skipped while a player's ping > 250 ms, jitter > 100 ms, or the server is below 18.5 TPS / above 40 MSPT.
- **Checks:** `LungeSwap` (auto lunge), `NoSwingThrow` (silent pearl / wind charge throw), `MaceSwap` (auto mace).
- **Cases:** findings for one player within 10 minutes share a case id (e.g. `AG-1221-K7MA`).
- **Alert cooldown:** 30 s per player+check unless severity rises.
- **Circuit breaker:** if many different players flag the same check at once, its alerts pause for 15 minutes (still logged).
- **flags.log:** every finding (alert, shadow, muted) is written to `plugins/AquaGuard/flags.log`.
- **Modes:** per check `alert` or `shadow` (log only). Only checks marked `punishable: true` can ever punish, and only at HIGH.

## Requirements
- Java 21, Paper or Leaf 1.21.11
- **PacketEvents plugin 2.11.1+** in `plugins/`

## Build / test
```
gradle build     # also runs the unit tests (cheat patterns must flag, normal play must not)
```
Jar: `build/libs/AquaGuard-0.3.0.jar`.

## Install
1. Put PacketEvents and the AquaGuard jar in `plugins/`, start once, edit `plugins/AquaGuard/config.yml`.
2. Discord: paste a webhook URL into `discord.webhook-url`, set `discord.enabled: true`, `/aquaguard reload`.
3. `/aquaguard testalert` to verify in-game + Discord. `/aquaguard status` shows checks, lag gate and paused checks.

## Tuning advice
Start every check in `mode: shadow`, read `flags.log` while normal players fight, then move checks to `alert`.
There is no punishment setting. Checks only log, count, or alert staff.

## Known limits
- Off-hand items are not tracked (only main-hand throws are checked).
- The hotbar is sampled every 2 ticks, so a swap right after an inventory change can be misread for ~100 ms.
- Clients older than 1.21.2 send no tick-end marker, so these checks do not run for them.
- Bedrock (Geyser) players are not specially handled yet.
