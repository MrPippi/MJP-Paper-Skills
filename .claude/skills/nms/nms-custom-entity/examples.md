# examples — nms-custom-entity

## Example 1: Extend Zombie and Boost Attributes

**Input:**
```
package_name: com.example.entities
entity_class_name: BossZombie
base_entity: Zombie
entity_id: my_boss_zombie
goal_class_name: FollowClosestPlayerGoal (from SKILL.md, faster and with a longer range)
```

**Output — BossZombie.java:**
```java
package com.example.entities;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes; // @1.21.11: import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.bukkit.Location;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.entity.CreatureSpawnEvent;

import java.util.Objects;

@SuppressWarnings("UnstableApiUsage")
public class BossZombie extends Zombie {

    public BossZombie(Level level) {
        super(EntityTypes.ZOMBIE, level); // @1.21.11: super(EntityType.ZOMBIE, level);
        setBase(Attributes.MAX_HEALTH, 200.0D);
        setBase(Attributes.ATTACK_DAMAGE, 15.0D);
        setBase(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
        this.setHealth(this.getMaxHealth());
    }

    private void setBase(Holder<Attribute> attribute, double value) {
        Objects.requireNonNull(this.getAttribute(attribute)).setBaseValue(value);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.5D, false));
        this.goalSelector.addGoal(2, new FollowClosestPlayerGoal(this, 2.0D, 64.0D)); // charge in while there is no target in sight
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    /** Main thread only. Returns null when another plugin cancelled the spawn. */
    public static org.bukkit.entity.Zombie spawn(Location loc) {
        ServerLevel level = ((CraftWorld) loc.getWorld()).getHandle();
        BossZombie boss = new BossZombie(level);
        boss.snapTo(loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        boss.setPersistenceRequired();
        return level.addFreshEntity(boss, CreatureSpawnEvent.SpawnReason.CUSTOM)
            ? (org.bukkit.entity.Zombie) boss.getBukkitEntity() : null;
    }
}
```

**Usage:**
```java
org.bukkit.entity.Zombie boss = BossZombie.spawn(player.getLocation());
if (boss != null) {
    boss.customName(Component.text("Blood Lord", NamedTextColor.DARK_RED, TextDecoration.BOLD));
}
```

To keep the boss AI after a restart, give it its own value for the `custom_entity` key and a branch in `CustomEntityReloader`.

---

## Example 2: Goal That Patrols Around a Player

**Input:**
```
package_name: com.example.entities
entity_class_name: GuardianEntity
base_entity: IronGolem
entity_id: patrol_guardian
goal_class_name: CirclePatrolGoal
```

**Output — CirclePatrolGoal.java:**
```java
public class CirclePatrolGoal extends Goal {
    private final Mob mob;
    private final Player target;
    private final double radius;
    private double angle;

    public CirclePatrolGoal(Mob mob, Player target, double radius) {
        this.mob = mob;
        this.target = target;
        this.radius = radius;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return target.isAlive();
    }

    @Override
    public void tick() {
        angle += 0.05;
        double x = target.getX() + Math.cos(angle) * radius;
        double z = target.getZ() + Math.sin(angle) * radius;
        double y = target.getY();
        mob.getNavigation().moveTo(x, y, z, 1.0D);
    }
}
```

---

## Example 3: Replace Vanilla-Spawned Zombies (With a Custom Version)

**Input:**
```
package_name: com.example.entities
entity_class_name: CustomZombie (from SKILL.md)
base_entity: Zombie
```

**Output — EntityListener.java:**
```java
package com.example.entities;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;

public final class EntityListener implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        // Only natural spawns; our own spawn below uses CUSTOM, so it does not come back here
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) return;
        // The exact type: husks, drowned and zombie villagers are also org.bukkit.entity.Zombie
        if (event.getEntityType() != org.bukkit.entity.EntityType.ZOMBIE) return;

        event.setCancelled(true); // Cancel the vanilla spawn
        EntitySpawner.spawnCustomZombie(event.getLocation());
    }
}
```

---

## Example 4: Boss With a Custom Health Bar (Using Bukkit BossBar)

**Input:**
```
package_name: com.example.entities
entity_class_name: AncientGuardian
base_entity: Zombie
```

**Usage: spawn + attach a BossBar:**
```java
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;

public void summonBoss(Location loc) {
    Entity boss = EntitySpawner.spawnAncientGuardian(loc);
    UUID bossId = boss.getUniqueId();

    BossBar bar = BossBar.bossBar(
        Component.text("Ancient Guardian", NamedTextColor.DARK_RED),
        1.0f,
        BossBar.Color.RED,
        BossBar.Overlay.PROGRESS);
    Set<Player> shown = new HashSet<>();

    // Refresh twice a second; stop the task and hide the bar once the boss is gone
    Bukkit.getScheduler().runTaskTimer(plugin, task -> {
        if (!(Bukkit.getEntity(bossId) instanceof LivingEntity living) || living.isDead()) {
            shown.forEach(p -> p.hideBossBar(bar));
            task.cancel();
            return;
        }
        AttributeInstance max = living.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = max == null ? 1.0 : max.getValue();
        bar.progress((float) Math.max(0.0, Math.min(1.0, living.getHealth() / maxHealth)));

        // Show to players within 50 blocks, hide from the ones who left that range
        Set<Player> nearby = new HashSet<>(living.getWorld().getNearbyPlayers(living.getLocation(), 50));
        nearby.stream().filter(shown::add).forEach(p -> p.showBossBar(bar));
        shown.removeIf(p -> {
            if (nearby.contains(p)) return false;
            p.hideBossBar(bar);
            return true;
        });
    }, 0L, 10L);
}
```
