---
name: nms-custom-entity
description: "建立自定義 NMS 實體：繼承現有 Mob 類別、自訂 PathfinderGoal、替換 vanilla 實體行為 / Create custom NMS entities with custom PathfinderGoal AI"
---

# NMS Custom Entity

## Skill Name

`nms-custom-entity`

## Purpose

Extend an NMS Mob class and override `registerGoals()` to add custom `PathfinderGoal`s for custom AI behavior. Suited to custom bosses, NPCs, guards, and similar scenarios.

### Related Skills

- Bots that need a player appearance and real-player behavior (crits, shield blocking, knockback) → [`nms-fake-player`](../nms-fake-player/SKILL.md)
- If a mob only needs adjusted attributes or AI goals, try the Paper API first before NMS: `paper-mob-goals` adds and removes goals without an entity class, `Attribute` covers attributes

## NMS Version Requirements

- Paper 1.21.11 / 26.3 (both compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- `paper-plugin.yml` is the usual descriptor for Paper plugins; NMS access itself does not depend on it
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper (see `references/paper-nms-platform.md` §9)

## Triggers

- 「自定義實體」「custom entity」「NMS AI」
- 「PathfinderGoal」「自訂 mob」「custom mob」
- 「entity goal」「custom zombie」「replace entity」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `package_name` | `com.example.entities` | Package of the generated classes |
| `entity_class_name` | `CustomZombie` | Custom entity class name |
| `base_entity` | `Zombie` | NMS base class to extend |
| `entity_id` | `my_custom_zombie` | Registration ID (namespaced) |
| `goal_class_name` | `FollowClosestPlayerGoal` | Custom goal class name |

## Outputs

- `CustomZombie.java` — custom entity extending `net.minecraft.world.entity.monster.zombie.Zombie`
- `FollowClosestPlayerGoal.java` — custom `PathfinderGoal` template
- `EntitySpawner.java` — spawn utility class
- `CustomEntityReloader.java` — puts the custom class back after a chunk reload or restart
- `EntityListener.java` (optional, see examples.md) — replaces vanilla spawns with the custom entity

## Build Setup

See [`references/paper-nms-platform.md`](references/paper-nms-platform.md).

## Code Template

### `CustomZombie.java`

```java
package com.example.entities;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

@SuppressWarnings("UnstableApiUsage")
public class CustomZombie extends Zombie {

    public CustomZombie(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        // Attributes belong to the EntityType, so a subclass reusing EntityType.ZOMBIE changes its own base values here.
        // A static createAttributes() would never be called. When loaded from disk, the saved values replace these.
        setBase(Attributes.MAX_HEALTH, 40.0D);
        setBase(Attributes.ATTACK_DAMAGE, 8.0D);
        setBase(Attributes.MOVEMENT_SPEED, 0.3D);
        this.setHealth(this.getMaxHealth());
    }

    private void setBase(Holder<Attribute> attribute, double value) {
        AttributeInstance instance = this.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    /** Called by the superclass constructor: fields of this class are not initialized yet. */
    @Override
    protected void registerGoals() {
        // Swimming (required)
        this.goalSelector.addGoal(0, new FloatGoal(this));

        // Melee attack. Lower number = higher priority: it needs the MOVE flag, so it must come before the follow goal or it never runs
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0D, false));

        // Custom: walk to the nearest player while there is no attack target (e.g. no line of sight yet)
        this.goalSelector.addGoal(3, new FollowClosestPlayerGoal(this, 1.2D, 32.0D));

        // Look around randomly
        this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));

        // Target selector: players first
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }
}
```

### `FollowClosestPlayerGoal.java`

```java
package com.example.entities;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;

@SuppressWarnings("UnstableApiUsage")
public class FollowClosestPlayerGoal extends Goal {

    private final Mob mob;
    private final double speed;
    private final double range;
    private Player target;

    public FollowClosestPlayerGoal(Mob mob, double speed, double range) {
        this.mob = mob;
        this.speed = speed;
        this.range = range;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        this.target = this.mob.level().getNearestPlayer(this.mob, this.range);
        return this.target != null && !this.target.isCreative() && !this.target.isSpectator();
    }

    @Override
    public boolean canContinueToUse() {
        return this.target != null
            && this.target.isAlive()
            && this.mob.distanceToSqr(this.target) < this.range * this.range;
    }

    @Override
    public void start() {
        this.mob.getNavigation().moveTo(this.target, this.speed);
    }

    @Override
    public void stop() {
        this.target = null;
        this.mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (this.target == null) return;
        this.mob.getLookControl().setLookAt(this.target, 30.0F, 30.0F);
        // Re-plan the path every 10 ticks
        if (this.mob.tickCount % 10 == 0) {
            this.mob.getNavigation().moveTo(this.target, this.speed);
        }
    }
}
```

### `EntitySpawner.java`

```java
package com.example.entities;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes; // @1.21.11: import net.minecraft.world.entity.EntityType;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.persistence.PersistentDataType;

@SuppressWarnings("UnstableApiUsage")
public final class EntitySpawner {

    /** Marks our entities on disk: they are saved as plain zombies, see {@link CustomEntityReloader}. Use your plugin's own namespace. */
    static final NamespacedKey CUSTOM_ENTITY = new NamespacedKey("myplugin", "custom_entity");
    static final String CUSTOM_ZOMBIE = "custom_zombie";

    private EntitySpawner() {}

    /**
     * Spawns the custom zombie at the given location. Must be called on the main thread.
     */
    public static org.bukkit.entity.Entity spawnCustomZombie(Location loc) {
        ServerLevel level = ((CraftWorld) loc.getWorld()).getHandle();

        // 26.x: vanilla EntityType constants moved to EntityTypes (1.21.11 still uses EntityType)
        CustomZombie zombie = new CustomZombie(EntityTypes.ZOMBIE, level); // @1.21.11: CustomZombie zombie = new CustomZombie(EntityType.ZOMBIE, level);
        zombie.snapTo(loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());

        // Set a custom name (shown above the head)
        zombie.setCustomName(net.minecraft.network.chat.Component.literal("Custom Zombie").withStyle(net.minecraft.ChatFormatting.RED));
        zombie.setCustomNameVisible(true);
        zombie.setPersistenceRequired();   // otherwise it despawns when no player is near
        zombie.getBukkitEntity().getPersistentDataContainer().set(CUSTOM_ENTITY, PersistentDataType.STRING, CUSTOM_ZOMBIE);

        level.addFreshEntity(zombie, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
        return zombie.getBukkitEntity();
    }
}
```

### `CustomEntityReloader.java`

```java
package com.example.entities;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes; // @1.21.11: import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * A custom entity is saved under its vanilla type, so after a chunk reload or restart the server creates a plain zombie:
 * health and name survive, the custom AI does not. This replaces it with a {@link CustomZombie} holding the same data.
 * Register it in onEnable and call {@link #reloadAll} once for chunks that are already loaded. Main thread only.
 */
@SuppressWarnings("UnstableApiUsage")
public final class CustomEntityReloader implements Listener {

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        event.getEntities().forEach(CustomEntityReloader::restore);
    }

    public void reloadAll(Server server) {
        for (World world : server.getWorlds()) {
            world.getEntitiesByClass(Zombie.class).forEach(CustomEntityReloader::restore);
        }
    }

    private static void restore(Entity entity) {
        String type = entity.getPersistentDataContainer().get(EntitySpawner.CUSTOM_ENTITY, PersistentDataType.STRING);
        net.minecraft.world.entity.Entity old = ((CraftEntity) entity).getHandle();
        if (!EntitySpawner.CUSTOM_ZOMBIE.equals(type) || old instanceof CustomZombie || !(old.level() instanceof ServerLevel level)) {
            return;
        }
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, old.registryAccess());
        old.saveWithoutId(output);
        CompoundTag data = output.buildResult();

        CustomZombie zombie = new CustomZombie(EntityTypes.ZOMBIE, level); // @1.21.11: CustomZombie zombie = new CustomZombie(EntityType.ZOMBIE, level);
        zombie.load(TagValueInput.create(ProblemReporter.DISCARDING, old.registryAccess(), data));
        entity.remove();                      // first: both have the same UUID
        level.addFreshEntity(zombie, null);   // null: no CreatureSpawnEvent, nothing new is spawning
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/
├── MyNmsPlugin.java
└── entities/
    ├── CustomZombie.java
    ├── FollowClosestPlayerGoal.java
    ├── EntitySpawner.java
    ├── CustomEntityReloader.java
    └── EntityListener.java
```

## Thread Safety

- ⚠️ Entity creation, `addFreshEntity()`, and `snapTo()` **must run on the main thread**
- ⚠️ `PathfinderGoal.tick()` is called by NMS in the main-thread tick loop; do not do expensive work
- ⚠️ Make sure the chunk is loaded when accessing `mob.level()`
- ✅ Path data can be precomputed async, but `Navigation.moveTo()` must be called on the main thread
- See [`references/nms-threading.md`](references/nms-threading.md)

## Fallback

| Error | Cause | Fix |
|------|------|------|
| Entity does not move | `Goal.canUse()` never returns true | Add logging to check whether the target is being filtered out |
| Entity follows the player but never attacks | The follow goal has a lower number than the melee goal and both need the `MOVE` flag | Give the attack goal the lower number |
| Entity disappears when no player is near | Not marked persistent | `zombie.setPersistenceRequired()` |
| Custom AI is gone after a chunk reload or restart | The entity is saved as its vanilla type and loaded as the vanilla class | Register `CustomEntityReloader` and call `reloadAll` in `onEnable` |
| Attributes have no effect | A static `createAttributes()` on the subclass is never called; attributes belong to the `EntityType` | Set the base values in the constructor, then `setHealth(getMaxHealth())` |
| Zombie subclass burns in daylight | Vanilla burns every type in `#minecraft:burn_in_daylight` when `Mob#isSunBurnTick()` is true. `Zombie#setShouldBurnInDay(false)` does not prevent it on 1.21.11 and 26.3: nothing in the burn check reads that flag | Override it in the subclass: `@Override public boolean isSunBurnTick() { return false; }`, or cancel the plain `EntityCombustEvent` (not its `ByBlock` / `ByEntity` subclasses) |
| Client shows a blank entity | Entity type does not exist on the client | Extend a vanilla type (such as `Zombie`) instead of creating a new `EntityType` |
| `NullPointerException` in `registerGoals` | It uses a field of the subclass; the superclass constructor calls it before those are assigned | Add that goal in the constructor, after `super(...)` |
| Vanilla goals still run | `super.registerGoals()` was called, or goals were added from outside | Do not call `super`, or clear first: `goalSelector.removeAllGoals(g -> true)` |
