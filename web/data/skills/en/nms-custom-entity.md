# NMS Custom Entity

## Purpose

Extend an NMS Mob class and override `registerGoals()` to add custom `PathfinderGoal`s, implementing custom AI behavior. Suitable for custom bosses, NPCs, guards, and similar scenarios.

---

## Platform Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- `paper-plugin.yml` is the usual descriptor for Paper plugins; NMS access itself does not depend on it
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper

---

## Generated Code

### CustomZombie.java

```java
import net.minecraft.world.entity.monster.zombie.Zombie; // Since 26.x it lives in the monster.zombie subpackage

@SuppressWarnings("UnstableApiUsage")
public class CustomZombie extends Zombie {

    public CustomZombie(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        setBase(Attributes.MAX_HEALTH, 40.0D);      // attributes belong to the EntityType; a subclass sets its own base values
        setBase(Attributes.ATTACK_DAMAGE, 8.0D);
        this.setHealth(this.getMaxHealth());
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0D, false));   // lower number first: attacking must come before following
        this.goalSelector.addGoal(3, new FollowClosestPlayerGoal(this, 1.2D, 32.0D));
        this.targetSelector.addGoal(1,
            new NearestAttackableTargetGoal<>(this, Player.class, true));
    }
}
```

### FollowClosestPlayerGoal.java (custom PathfinderGoal)

```java
public class FollowClosestPlayerGoal extends Goal {
    @Override public boolean canUse() { /* find the closest player */ }
    @Override public void start() { mob.getNavigation().moveTo(target, speed); }
    @Override public void tick() { /* re-plan the path every 10 ticks */ }
}
```

### CustomEntityReloader.java (puts the custom class back after a restart)

```java
@EventHandler
public void onEntitiesLoad(EntitiesLoadEvent event) {   // it is saved as a plain zombie, so its AI is gone after loading
    event.getEntities().forEach(CustomEntityReloader::restore);   // those with our PDC tag become CustomZombie again, same data
}
```

---

## Common Mistakes

- To stop daylight burning, override `isSunBurnTick()` in the subclass and return `false`; `setShouldBurnInDay(false)` has no effect on 1.21.11 and 26.3
- Nobody calls a static `createAttributes()` on the subclass, so those attributes never apply: use `getAttribute(...).setBaseValue(...)` in the constructor, then `setHealth(getMaxHealth())`
- When the follow goal has a higher priority than the melee goal, both need `MOVE` and the entity only walks along, never attacks
- The custom class is not saved: mark the entity in its PDC, swap it back in `EntitiesLoadEvent`, and handle already loaded chunks in `onEnable`

All of this is runtime-verified on Paper 26.3 and 1.21.11 (health, damage, actually attacking a player, still the custom class after a restart).

---

## Thread Safety

- Entity creation and `addFreshEntity()` must be on the main thread
- `PathfinderGoal.tick()` is called on the main thread by the NMS tick loop
