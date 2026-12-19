---
name: paper-mob-goals
description: "Paper Mob Goal API 自訂生物 AI（不用 NMS）：移除或加入行為目標、Pathfinder 尋路、目標選擇；重啟、區塊重載或跨世界後 Goal 會消失，以 PDC 標記自動補回；插件停用時移除、每 2 tick 才執行一次、優先權與旗標衝突、Brain 生物的限制 / Custom mob AI with Paper's Mob Goal API, no NMS: remove and add goals, the Pathfinder, target selection; goals are lost on restart, chunk reload and world change and are re-applied from a PDC tag; removal on disable, ticking every second tick, priorities and flag conflicts, limits of brain-based mobs"
---

# Paper Mob Goals

## Skill Name

`paper-mob-goals`

## Purpose

Change what a vanilla mob does: stand guard, escort a player, attack only monsters. `Bukkit.getMobGoals()` gives access to the same goal selectors the vanilla AI uses, so no NMS entity class is needed. The template is a guard that attacks monsters near its post, ignores players and walks back.

| Problem | Approach in this template |
|------|------|
| Goals are not saved: after a restart or chunk reload the guard is an ordinary mob again | The post is stored in the entity's PDC; `EntityAddToWorldEvent` installs the goals again |
| Goals are doubled when they are installed twice | Every goal has a `GoalKey`; `removeGoal(mob, key)` first |
| The plugin is disabled but its goals keep running | `onDisable` removes them from every loaded guard |
| The mob does two things at once or never starts the new goal | Declare the right `GoalType`s and pick a priority: the lower number wins |
| Searching for targets every tick is expensive | A scan counter in `shouldActivate()` |
| The mob stands still behind an obstacle | Ask for a new path at intervals, and teleport home after a time limit |

Observed at runtime (Paper 26.3 and 1.21.11, one simulated player nearby):

| Behavior | Result |
|------|------|
| Goals added to a mob, then a server restart | gone; with the PDC tag and `EntityAddToWorldEvent` they are back |
| Mob teleported to another world | gone as well: the server creates a new entity there. `EntityAddToWorldEvent` fires for it |
| `tick()` of a running goal | called every **second** tick, not every tick |
| `removeGoal` on a running goal | `stop()` is called first |
| `getAllGoals` of a villager | empty: villagers are controlled by a brain, not by goals (full list below) |
| Guard moved 15 blocks away from its post | walked back by itself |

## Paper Version Requirements

- Paper 1.21.11 / 26.3: `MobGoals`, `Goal`, `GoalKey`, `GoalType`, `Pathfinder#findPath(Location)`, `moveTo` have the same signatures on both; compile-verified on both. `findPath(Location, int reachRange)` exists only on 26.3
- **Folia**: goals run on the mob's own region thread, so they may touch that mob and its surroundings only. Use the entity scheduler for everything that installs or removes goals from outside (see `paper-folia-scheduler`). Not tested on Folia
- **Spigot**: Paper only. Spigot has neither the goal API nor `Pathfinder`; use `nms-custom-entity`

## Triggers

- 「生物 AI」「Mob Goal API」「MobGoals」「GoalKey」「VanillaGoal」「Pathfinder」「尋路」
- 「守衛」「護衛」「跟隨玩家」「mob AI without NMS」「怪物不攻擊玩家」「getMobGoals」「moveTo」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `mob_type` | `IRON_GOLEM`, `HUSK` | A goal-based mob with a melee or ranged attack |
| `behavior` | guard a post, attack monsters | What it should do and what it must not do |
| `radius` | `8` | How far from the post it may go without a target |

## Outputs

- `ReturnToPostGoal.java` — `MOVE` goal with path retries and a teleport fallback
- `AttackMonstersGoal.java` — `TARGET` goal with a scan interval
- `GuardGoals.java` — installs and removes the goal set of one mob
- `Guards.java` — spawns guards, re-installs goals when an entity is added to a world
- `GuardPlugin.java` — wiring

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md). Only `paper-api` (`compileOnly`).

## Code Template

### `ReturnToPostGoal.java`

```java
package com.example.guard;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import org.bukkit.Location;
import org.bukkit.entity.Mob;

import java.util.EnumSet;

/** Walks back to the post when the mob is too far away and has nothing to attack. */
public final class ReturnToPostGoal implements Goal<Mob> {

    private static final double SPEED = 1.0;
    private static final double ARRIVED_SQUARED = 2.0 * 2.0;
    /** tick() runs every second tick, so 10 calls are one second. */
    private static final int CALLS_PER_SECOND = 10;
    private static final int GIVE_UP_CALLS = 30 * CALLS_PER_SECOND;

    private final GoalKey<Mob> key;
    private final Mob mob;
    private final Location post;
    private final double radiusSquared;
    private int calls;

    public ReturnToPostGoal(GoalKey<Mob> key, Mob mob, Location post, double radius) {
        this.key = key;
        this.mob = mob;
        this.post = post.clone();
        this.radiusSquared = radius * radius;
    }

    @Override
    public boolean shouldActivate() {
        return mob.getTarget() == null && distanceSquared() > radiusSquared;
    }

    @Override
    public boolean shouldStayActive() {
        return mob.getTarget() == null && distanceSquared() > ARRIVED_SQUARED;
    }

    @Override
    public void start() {
        calls = 0;
        mob.getPathfinder().moveTo(post, SPEED);
    }

    @Override
    public void tick() {
        calls++;
        if (calls >= GIVE_UP_CALLS) {
            calls = 0;
            mob.teleportAsync(post);                       // walled in or pushed into a hole
        } else if (calls % CALLS_PER_SECOND == 0 && !mob.getPathfinder().hasPath()) {
            mob.getPathfinder().moveTo(post, SPEED);       // a path ends early when the destination is far away: ask again
        }
    }

    @Override
    public void stop() {
        mob.getPathfinder().stopPathfinding();
    }

    @Override
    public GoalKey<Mob> getKey() {
        return key;
    }

    @Override
    public EnumSet<GoalType> getTypes() {
        return EnumSet.of(GoalType.MOVE);
    }

    /** 0 in another world: Location#distanceSquared would throw there. */
    private double distanceSquared() {
        Location at = mob.getLocation();
        return at.getWorld().equals(post.getWorld()) ? at.distanceSquared(post) : 0;
    }
}
```

### `AttackMonstersGoal.java`

```java
package com.example.guard;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.function.Predicate;

/** Picks the nearest monster as target. The mob's own vanilla attack goal does the walking and hitting. */
public final class AttackMonstersGoal implements Goal<Mob> {

    /** shouldActivate() is asked every second tick; scanning entities that often is wasteful. */
    private static final int SCAN_EVERY = 10;
    private static final double FORGET_FACTOR = 1.5;

    private final GoalKey<Mob> key;
    private final Mob mob;
    private final double range;
    private final Predicate<Entity> friend;
    private int untilScan;
    private LivingEntity found;

    public AttackMonstersGoal(GoalKey<Mob> key, Mob mob, double range, Predicate<Entity> friend) {
        this.key = key;
        this.mob = mob;
        this.range = range;
        this.friend = friend;
        this.untilScan = Math.floorMod(mob.getEntityId(), SCAN_EVERY);      // guards do not all scan on the same tick
    }

    @Override
    public boolean shouldActivate() {
        if (--untilScan > 0) {
            return false;
        }
        untilScan = SCAN_EVERY;
        found = mob.getNearbyEntities(range, range / 2, range).stream()
                .filter(e -> e instanceof Monster && !friend.test(e) && e.isValid() && mob.hasLineOfSight(e))
                .map(LivingEntity.class::cast)
                .min(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(mob.getLocation())))
                .orElse(null);
        return found != null;
    }

    @Override
    public boolean shouldStayActive() {
        return found != null && found.isValid() && found.equals(mob.getTarget()) && found.getWorld().equals(mob.getWorld())
                && found.getLocation().distance(mob.getLocation()) <= range * FORGET_FACTOR;
    }

    @Override
    public void start() {
        mob.setTarget(found);                  // fires EntityTargetEvent; if it is cancelled the goal ends by itself
    }

    @Override
    public void stop() {
        if (found != null && found.equals(mob.getTarget())) {
            mob.setTarget(null);
        }
        found = null;                          // do not keep a removed entity in memory
    }

    @Override
    public GoalKey<Mob> getKey() {
        return key;
    }

    @Override
    public EnumSet<GoalType> getTypes() {
        return EnumSet.of(GoalType.TARGET);
    }
}
```

### `GuardGoals.java`

```java
package com.example.guard;

import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.entity.ai.MobGoals;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.plugin.Plugin;

import java.util.function.Predicate;

/** The goal set of a guard. Installing twice is the same as installing once. */
public final class GuardGoals {

    /**
     * Lower numbers win; vanilla attack goals use 1 to 4 and strolling 4 to 8. Returning may be 1 because it ends by itself
     * as soon as the mob has a target, so it never blocks an attack.
     */
    private static final int RETURN_PRIORITY = 1;
    private static final int TARGET_PRIORITY = 1;

    private final GoalKey<Mob> returnKey;
    private final GoalKey<Mob> targetKey;
    private final double radius;

    public GuardGoals(Plugin plugin, double radius) {
        this.returnKey = GoalKey.of(Mob.class, new NamespacedKey(plugin, "return_to_post"));
        this.targetKey = GoalKey.of(Mob.class, new NamespacedKey(plugin, "attack_monsters"));
        this.radius = radius;
    }

    public void install(Mob mob, Location post, Predicate<Entity> friend) {
        MobGoals goals = Bukkit.getMobGoals();
        uninstall(mob);
        // Everything that picks a target (players, villagers, "hurt by") goes; attack, float and look goals stay
        goals.removeAllGoals(mob, GoalType.TARGET);
        mob.setTarget(null);
        goals.addGoal(mob, TARGET_PRIORITY, new AttackMonstersGoal(targetKey, mob, radius, friend));
        goals.addGoal(mob, RETURN_PRIORITY, new ReturnToPostGoal(returnKey, mob, post, radius));
    }

    /** Removes this plugin's goals. The vanilla target goals come back when the mob is loaded the next time. */
    public void uninstall(Mob mob) {
        Bukkit.getMobGoals().removeGoal(mob, returnKey);
        Bukkit.getMobGoals().removeGoal(mob, targetKey);
    }

    public boolean installed(Mob mob) {
        return Bukkit.getMobGoals().hasGoal(mob, returnKey) && Bukkit.getMobGoals().hasGoal(mob, targetKey);
    }
}
```

### `Guards.java`

```java
package com.example.guard;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Guards are ordinary persistent mobs with a PDC tag. The tag survives restarts, the goals do not: they are installed whenever
 * a tagged mob is added to a world (spawned, loaded from disk, or moved to another world).
 */
public final class Guards implements Listener {

    private final Plugin plugin;
    private final NamespacedKey postKey;
    private final GuardGoals goals;

    public Guards(Plugin plugin, double radius) {
        this.plugin = plugin;
        this.postKey = new NamespacedKey(plugin, "guard_post");
        this.goals = new GuardGoals(plugin, radius);
    }

    /** Spawns a guard whose post is {@code post}. */
    public <T extends Mob> T spawn(Location post, Class<T> type) {
        return post.getWorld().spawn(post, type, mob -> {
            // in the consumer, so EntityAddToWorldEvent already sees the tag
            mob.getPersistentDataContainer().set(postKey, PersistentDataType.LIST.doubles(), List.of(post.getX(), post.getY(), post.getZ()));
            mob.setPersistent(true);
            mob.setRemoveWhenFarAway(false);
            mob.setCanPickupItems(false);
        });
    }

    @EventHandler
    public void onAdd(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Mob mob && isGuard(mob)) {
            install(mob);
        }
    }

    /** Call from onEnable after registering the listener: mobs that are loaded already fire no event. */
    public void installLoaded() {
        forEachLoaded(this::install);
    }

    /** Call from onDisable. A goal left behind keeps running with the classes of the disabled plugin. */
    public void uninstallLoaded() {
        forEachLoaded(goals::uninstall);
    }

    public boolean isGuard(Entity entity) {
        return entity.getPersistentDataContainer().has(postKey);
    }

    public boolean hasGoals(Mob mob) {
        return goals.installed(mob);
    }

    private void install(Mob mob) {
        post(mob).ifPresentOrElse(post -> goals.install(mob, post, this::isGuard),
                () -> plugin.getLogger().warning("Guard " + mob.getUniqueId() + " has a damaged post and stays a normal mob"));
    }

    /** The post in the mob's current world: a guard taken to another world guards the same coordinates there. */
    private Optional<Location> post(Mob mob) {
        List<Double> xyz = mob.getPersistentDataContainer().get(postKey, PersistentDataType.LIST.doubles());
        return xyz == null || xyz.size() != 3 ? Optional.empty()
                : Optional.of(new Location(mob.getWorld(), xyz.get(0), xyz.get(1), xyz.get(2)));
    }

    private void forEachLoaded(Consumer<Mob> action) {
        for (World world : Bukkit.getWorlds()) {
            for (Mob mob : world.getEntitiesByClass(Mob.class)) {
                if (isGuard(mob)) {
                    action.accept(mob);
                }
            }
        }
    }
}
```

### `GuardPlugin.java`

```java
package com.example.guard;

import org.bukkit.plugin.java.JavaPlugin;

public final class GuardPlugin extends JavaPlugin {

    private static final double DEFAULT_RADIUS = 8;

    private Guards guards;

    @Override
    public void onEnable() {
        guards = new Guards(this, getConfig().getDouble("radius", DEFAULT_RADIUS));
        getServer().getPluginManager().registerEvents(guards, this);
        guards.installLoaded();
        // Spawn a guard from a command: guards.spawn(player.getLocation(), IronGolem.class)
    }

    @Override
    public void onDisable() {
        if (guards != null) {
            guards.uninstallLoaded();
        }
    }

    public Guards guards() {
        return guards;
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/guard/
├── ReturnToPostGoal.java    <- MOVE goal
├── AttackMonstersGoal.java  <- TARGET goal
├── GuardGoals.java          <- priorities, install / uninstall
├── Guards.java              <- PDC tag, EntityAddToWorldEvent
└── GuardPlugin.java
```

## Thread Safety

- Goals run on the main thread (Folia: the mob's region thread) as part of the entity tick. No IO, no waiting; a slow `shouldActivate()` costs every mob that has the goal
- Add and remove goals on the main thread only
- See [`references/paper-threading.md`](references/paper-threading.md)

### How goals are chosen

| Topic | Rule |
|------|------|
| Cycle | Every second tick: running goals are asked `shouldStayActive()`, then the others `shouldActivate()`, then every running goal gets `tick()` |
| Flags | Two goals that share a type (`MOVE`, `LOOK`, `JUMP`, `TARGET`) never run together |
| Priority | A goal replaces a running one only if its number is **lower**. Equal numbers do not replace each other |
| `TARGET` goals | Live in a separate selector; `addGoal` puts a goal there if its types contain `TARGET`. Do not mix `TARGET` with other types in one goal |
| `GoalType.UNKNOWN_BEHAVIOR` | Runs beside movement, looking and targeting. Use it for effects, never for movement |
| Default `shouldStayActive()` | Calls `shouldActivate()`; with a scan counter in there the goal would stop at once, so override it |
| Removing one vanilla goal | `removeGoal(mob, VanillaGoal.RANDOM_STROLL)`; list what a mob has with `getAllGoals(mob)` |
| A mob that never attacks | Target goals only choose the target. Passive mobs have no attack goal and no attack damage attribute: use a hostile mob or an iron golem |

### Which mobs work

Goals control most monsters and animals. These mobs have no goals at all (runtime list, the same on 26.3 and 1.21.11): allay, armadillo, axolotl, bat, breeze, camel, camel husk, copper golem, creaking, ender dragon, frog, giant, goat, hoglin, nautilus, piglin, piglin brute, sniffer, villager, warden, zoglin, zombie nautilus. Most of them use a **brain**, which keeps giving its own movement orders next to your goal. Pick another mob, or replace the brain with `nms-custom-entity`.

The type also decides who attacks the guard: iron golems attack husks and zombies, zombies attack iron golems.

`setAware(false)` switches off goals and targeting (gravity and knockback still work). It is the simplest way to get a standing NPC, and your own goals do not run either.

## Fallback

| Error | Cause | Fix |
|------|------|------|
| Guards are normal mobs after a restart or after players left the area | Goals are not saved with the entity | PDC tag plus `EntityAddToWorldEvent` (this template) |
| Guards have no goals after `/reload` or a plugin manager reload | Entities were loaded before the listener existed | `installLoaded()` in `onEnable` |
| Errors from an entity tick after the plugin was disabled or replaced | The goal kept running with the old classes | `uninstallLoaded()` in `onDisable` |
| The mob jitters or walks back and forth | Two systems move it: a second `MOVE` goal, a task calling `moveTo`, or a brain | One `MOVE` goal at a time; remove the stroll goals or use a lower number |
| `moveTo` returns `false` | No path: the destination is unreachable or in an unloaded chunk, or the mob is in the air | Retry later, teleport after a limit |
| The mob stops after part of the way | The length of a path is limited by the follow range | Ask again when `hasPath()` is false (this template), or raise `Attribute.FOLLOW_RANGE` |
| Timers in a goal run twice as long as expected | `tick()` is called every second tick | Count calls: 10 per second |
| `IllegalArgumentException: Cannot measure distance between ... and ...` | Locations in different worlds | Compare the worlds first |
| A zombie guard turned into a drowned and lost its post | The conversion creates a new entity | Cancel `EntityTransformEvent` for guards |
