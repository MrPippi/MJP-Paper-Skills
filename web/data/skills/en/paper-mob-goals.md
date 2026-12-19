# Paper Mob Goals

## Purpose

`Bukkit.getMobGoals()` gives access to the goals the vanilla AI uses, so no NMS entity class is needed. The template is a guard: it attacks monsters near its post, ignores players and walks back.

| Problem | Approach |
|------|------|
| After a restart or chunk reload the guard is an ordinary mob | The post is stored in the entity's PDC; `EntityAddToWorldEvent` installs the goals again |
| Goals are doubled when installed twice | `removeGoal(mob, key)` first |
| Goals keep running after the plugin is disabled | `onDisable` removes them from every loaded guard |
| The new goal never starts | Declare the right `GoalType` and pick a priority; the lower number wins |

---

## Platform Requirements

- Paper 1.21.11 / 26.3: same signatures, compile- and runtime-verified on both; `findPath(Location, int)` exists only on 26.3
- **Folia**: goals run on the mob's own region; not tested on Folia
- **Spigot**: has no such API, use `nms-custom-entity`

---

## Generated Code

| File | Role |
|------|------|
| `ReturnToPostGoal.java` | `MOVE` goal: path retries, teleport after a time limit |
| `AttackMonstersGoal.java` | `TARGET` goal: searches at intervals |
| `GuardGoals.java` | Install and remove |
| `Guards.java` | Spawn guards, re-install goals |
| `GuardPlugin.java` | Wiring |

### Installing goals

```java
MobGoals goals = Bukkit.getMobGoals();
goals.removeGoal(mob, VanillaGoal.NEAREST_ATTACKABLE);
goals.removeGoal(mob, key);                          // never install twice
goals.addGoal(mob, 3, new ReturnToPostGoal(key, mob, post));
```

---

## Rules

- `tick()` runs only **every second tick**; scale counters accordingly
- A teleport to another world creates a new entity without the goals; `EntityAddToWorldEvent` covers that too
- These mobs have no goals at all (measured, the same on both versions). Most are controlled by a brain, so pick another mob: allay, armadillo, axolotl, bat, breeze, camel, camel husk, copper golem, creaking, ender dragon, frog, giant, goat, hoglin, nautilus, piglin, piglin brute, sniffer, villager, warden, zoglin, zombie nautilus

---

## Thread Safety

- Every goal method runs on the main thread; no database calls or waiting inside
- Install and remove goals on the main thread as well
