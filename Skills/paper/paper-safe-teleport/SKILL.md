---
name: paper-safe-teleport
description: "安全隨機傳送（RTP）與安全落點傳送：getChunkAtAsync 後在主執行緒判定、teleportAsync 完成後重新驗證、暖機移動取消與冷卻、預找落點池 / Safe random teleport and safe-location teleports on Paper with async chunk loading, re-validation, warmup, cooldowns and a spot pool"
---

# Paper Safe Teleport

## Skill Name

`paper-safe-teleport`

## Purpose

Implement teleports that never drop a player into lava, the void, or a wall: random teleport (RTP), landing-spot checks before teleporting to player-set points (homes, waypoints), plus warmup (stand still for N seconds) and cooldown.

Core approach:
- Use `World#getChunkAtAsync` first so Paper loads/generates chunks in the background; read blocks and judge safety only after the future completes on the **main thread**
- Keep the safety rules in one stateless class shared by RTP, homes, and paired teleports
- Cap the number of search attempts; if nothing is found, reply to the player instead of retrying forever
- Finish on the main thread after `Player#teleportAsync` completes; **re-validate** after every async stage (player online, not in combat, world unchanged)
- Optional pre-found spot pool: refill step by step, re-validate on take and invalidate immediately, so two players never land on the same spot in one tick

## Paper Version Requirements

- Paper 1.21.11 / 26.3 (templates are compile-verified on both, no differences)
- Pure Paper API, no Paperweight required
- Uses only `World`, `WorldBorder`, `HeightMap`, `Player#teleportAsync`, `BukkitScheduler`
- **Spigot**: Paper only — the core relies on `World#getChunkAtAsync` and `Entity#teleportAsync`

## Triggers

- "隨機傳送", "RTP", "random teleport", "/rtp", "wild"
- "安全傳送", "safe teleport", "安全落點", "safe location"
- "傳送暖機", "warmup", "冷卻", "teleport cooldown"
- "teleportAsync", "getChunkAtAsync", "落點池", "spot pool"

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `base_package` | `com.example.teleport` | Package of the generated classes |
| `world` | `world` | RTP target world |
| `min_radius` / `max_radius` | `500` / `5000` | Ring range around the world spawn (blocks) |
| `max_attempts` | `12` | Maximum random points tried per search |
| `warmup_ticks` | `100` | Warmup time (0 = no warmup) |
| `cooldown` | `PT5M` | Cooldown (ISO-8601 Duration) |
| `pool_size` | `4` | Pre-found spot pool capacity (0 = disabled) |

## Outputs

- `SafeLocationRules.java` — stateless safety checks (landing rules, Nether ceiling, world border)
- `SafeSpotFinder.java` — async spot search with an attempt cap
- `SafeSpotPool.java` — pre-found spot pool (step-wise refill, single-use take, chunk tickets)
- `TeleportGuard.java` — pre-teleport gate (combat status, etc.) that returns a denial reason
- `TeleportCooldowns.java` — cooldowns keyed by UUID and stored as timestamps
- `TeleportSettings.java` — immutable config
- `SafeTeleportService.java` — warmup -> search -> re-validate -> `teleportAsync` -> finish
- `WarmupListener.java` — cancel on movement and cleanup on quit

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md). Only `paper-api` (`compileOnly`) is required. Combat tagging is provided by [`paper-combat-tag`](../paper-combat-tag/SKILL.md); this skill integrates with it only through the `TeleportGuard` interface and has no compile-time dependency on it.

## Safe Location Rules

| Item | Rule |
|------|------|
| Floor block | Solid, not a liquid, not on the hazard list, not leaves |
| Body space | Feet (y+1) and head (y+2) are both passable and not liquid |
| Headroom | The block above (y+3) must also be passable, to avoid bumping the head when jumping or getting stuck |
| Hazard blocks | Lava, water, fire, campfires, magma blocks, powder snow, cactus, sweet berry bushes, pointed dripstone, wither roses, cobwebs, portals |
| Heightmap | Overworld-like worlds use `HeightMap.MOTION_BLOCKING_NO_LEAVES`, so players never land on tree canopies |
| Void | A highest block at the world's minimum height (no ground) counts as a failure |
| World border | The spot must satisfy `WorldBorder#isInside` |
| Nether | In a `World#hasCeiling()` world (the Nether) the highest block is the bedrock roof (y about 123-127), so scan down for a floor starting at `logicalHeight - 8` (120); the head never touches the bedrock layer and players never land on the roof at y >= 127 |

## Code Template

The full source lives in [`template.md`](template.md) (about 710 lines, compiled against Paper 1.21.11 and 26.3 in CI). **Read `template.md` before writing any code for this skill**, and copy from it instead of rebuilding the classes from the table below.

| File | Role |
|------|------|
| `SafeLocationRules.java` | Stateless safety checks: surface (`evaluate`), one exact height (`evaluateAt`), nearest spot (`findNearby`) |
| `SafeSpotFinder.java` | Async random search with an attempt cap |
| `TeleportGuard.java` | Pre-teleport gate that returns a denial reason |
| `TeleportCooldowns.java` | Cooldowns by UUID, stored as timestamps |
| `TeleportSettings.java` | Immutable config |
| `SafeSpotPool.java` | Pre-found spots with chunk tickets, single use |
| `SafeTeleportService.java` | One request per player: warmup, search, re-validate, `teleportAsync`, finish |
| `WarmupListener.java` | Cancels on movement, cleans up on quit |

All classes are in the base package.

## Recommended Directory Structure

```
src/main/java/com/example/teleport/
├── SafeLocationRules.java      <- stateless checks (shared by RTP/home/pair)
├── SafeSpotFinder.java         <- async spot search
├── SafeSpotPool.java           <- pre-found spot pool (optional)
├── TeleportGuard.java          <- gates such as combat status
├── TeleportCooldowns.java
├── TeleportSettings.java
├── SafeTeleportService.java
├── WarmupListener.java
└── TeleportPlugin.java         <- wiring (see examples.md)
```

## Thread Safety

- Treat both the `getChunkAtAsync` future and the `teleportAsync` completion callback as "back on the main thread"; the templates still use `onMain` as a safeguard and give up when `plugin.isEnabled()` is false (`runTask` throws `IllegalPluginAccessException` while the plugin is disabling)
- Carry only a `UUID` between async stages; call `getPlayer` / `getWorld` again afterwards and never hold a `Player` reference
- Block reads (`SafeLocationRules`), `WorldBorder`, and `addPluginChunkTicket` always run on the main thread
- The pool, warmup and active-request maps are accessed only on the main thread and need no locks; the cooldown map uses `ConcurrentHashMap` because persistence may read the snapshot on another thread
- See [`references/paper-threading.md`](references/paper-threading.md)
- Block teleporting during combat: integrate [`paper-combat-tag`](../paper-combat-tag/SKILL.md) through `TeleportGuard.blockWhileTagged`

## Fallback

| Problem | Cause | Solution |
|------|------|------|
| Never finds a spot | The range is mostly ocean/lava, or `max_attempts` is too small | Adjust the radius or raise the attempt count; the player already gets a message and it never retries forever |
| Teleported into an underground cave / tree top | `MOTION_BLOCKING_NO_LEAVES` was not used | Use the template's heightmap in overworld-like worlds; do not scan down from y=319 yourself |
| Nether teleport lands on the roof or inside bedrock | Used the highest block directly | In `hasCeiling()` worlds scan down from `logicalHeight - 8` |
| Teleported outside the border | Forgot to check `WorldBorder#isInside` | The rules already include it; keep it in any custom rules |
| Standing in fire or sweet berry bushes | Only checked "passable" | Also check each block above against the hazard list |
| Two players land on the same spot in one tick | The pool is not single-use | `take` removes first and then re-validates; no duplicate chunks in the pool |
| Player teleports despite entering combat during warmup | The gate is checked only at command start | Call `guard.denyReason` after every stage |
| Repeating `/rtp` starts many searches and teleports several times | Only the warmup was checked, and the cooldown is recorded after the teleport | Keep one active request per player from the command until success, failure or cancel (`active`), released on every path |
| Teleports to distant places always report an unsafe spot | The check ran in `runTask`, one tick after `getChunkAtAsync` completed; nothing keeps the chunk loaded until then | Check inside the callback (it runs on the main thread), or hold the chunk with `addPluginChunkTicket` |
| A home in a cave or basement ends up on the surface | `evaluate` / `findNearby` look for the highest floor and ignore Y | Check the saved height first with `evaluateAt` (examples.md, Example 2) |
| NPE after the player logs out | Holding a `Player` reference | Pass only the UUID, re-fetch afterwards, and check `isOnline()` |
| Cooldown disappears after a restart | Cooldowns live only in memory | Persist `snapshot()` and pass `restored` at startup |
| Pool chunks get unloaded | No chunk ticket held | `addPluginChunkTicket`; in `close()` remove the pool's own tickets one by one (`removePluginChunkTickets` would drop every ticket the plugin holds in that world) |
