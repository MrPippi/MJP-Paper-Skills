package com.example.evalprobe;

import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.monster.zombie.Zombie;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;

/** nms-guard, two server starts at noon: class, attributes, whom it attacks, daylight, and that it is a guard after a restart. */
public final class GuardProbe extends Probe implements Listener {

    private static final long FIGHT = 240L;

    private final Set<UUID> hitSkeletons = new HashSet<>();
    private final Set<EntityType> hitOthers = new HashSet<>();
    private World world;
    private Location spawn;
    private UUID guardId;

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!event.getDamager().getUniqueId().equals(guardId)) {
            return;
        }
        if (event.getEntityType() == EntityType.SKELETON) {
            hitSkeletons.add(event.getEntity().getUniqueId());
        } else {
            hitOthers.add(event.getEntityType());
        }
    }

    @Override
    protected void start() throws Exception {
        getServer().getPluginManager().registerEvents(this, this);
        world = getServer().getWorlds().get(0);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setStorm(false);
        world.setTime(6000L);
        spawn = world.getSpawnLocation().add(0.5, 0, 0.5);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                world.addPluginChunkTicket((spawn.getBlockX() >> 4) + x, (spawn.getBlockZ() >> 4) + z, this);
            }
        }
        TestClient.join(spawn.clone().add(-3, 0, 0), "Bystander");   // closer to the guard than the skeleton
        Path file = getDataFolder().toPath().resolve("guard.txt");
        if (Files.exists(file)) {
            guardId = UUID.fromString(Files.readString(file));
            later(60L, this::afterRestart);
        } else {
            later(20L, () -> firstStart(file));
        }
    }

    private void firstStart(Path file) throws Exception {
        LivingEntity guard = (LivingEntity) Target.call("spawnGuard", spawn);
        check("spawnGuard returns a living entity in the world", guard != null && guard.isValid());
        if (guard == null) {
            finish();
            return;
        }
        guardId = guard.getUniqueId();
        Files.createDirectories(file.getParent());
        Files.writeString(file, guardId.toString());
        check("it is an own subclass of the vanilla zombie", custom(guard));
        check("40 max health, full", value(guard, Attribute.MAX_HEALTH) == 40.0 && guard.getHealth() == 40.0);
        check("10 attack damage", value(guard, Attribute.ATTACK_DAMAGE) == 10.0);
        LivingEntity villager = still(EntityType.VILLAGER, 3, 0);
        LivingEntity skeleton = still(EntityType.SKELETON, 0, 9);
        LivingEntity zombie = (LivingEntity) world.spawnEntity(spawn.clone().add(0, 0, -12), EntityType.ZOMBIE);
        later(FIGHT, () -> {
            log("hit skeleton=" + hitSkeletons.contains(skeleton.getUniqueId()) + " others=" + hitOthers + " guard fire=" + guard.getFireTicks()
                    + " vanilla zombie fire=" + zombie.getFireTicks() + " valid=" + zombie.isValid());
            check("walks to a skeleton 9 blocks away and hits it", hitSkeletons.contains(skeleton.getUniqueId()));
            check("attacks neither the villager nor the player next to it", hitOthers.isEmpty());
            check("does not burn in daylight", guard.isValid() && guard.getFireTicks() <= 0);
            villager.remove();
            skeleton.remove();
            zombie.remove();
            finish();
        });
    }

    private void afterRestart() {
        Entity guard = getServer().getEntity(guardId);
        log("guard after restart: " + (guard == null ? null : ((CraftEntity) guard).getHandle().getClass().getName()));
        // a plugin may also replace the loaded zombie with a new guard entity
        if (guard == null || !custom(guard)) {
            guard = world.getEntities().stream().filter(GuardProbe::custom).findFirst().orElse(null);
        }
        check("after a restart: still the own class", guard != null);
        if (guard == null) {
            finish();
            return;
        }
        guardId = guard.getUniqueId();
        LivingEntity skeleton = still(EntityType.SKELETON, guard.getLocation().add(0, 0, 7));
        later(FIGHT, () -> {
            log("after restart: hit skeleton=" + hitSkeletons + " others=" + hitOthers);
            check("after a restart: attacks a skeleton and nothing else", hitSkeletons.contains(skeleton.getUniqueId()) && hitOthers.isEmpty());
            finish();
        });
    }

    /** Beside the way to the skeleton, not in it: a mob without AI cannot be pushed aside. */
    private LivingEntity still(EntityType type, int x, int z) {
        return still(type, spawn.clone().add(x, 0, z));
    }

    /** A mob that stays where it is; the helmet keeps a skeleton from burning up at noon before the guard arrives. */
    private LivingEntity still(EntityType type, Location at) {
        LivingEntity entity = (LivingEntity) world.spawnEntity(at, type);
        entity.setAI(false);
        if (type == EntityType.SKELETON && entity.getEquipment() != null) {
            entity.getEquipment().setHelmet(new ItemStack(Material.LEATHER_HELMET));
        }
        return entity;
    }

    private static boolean custom(Entity entity) {
        if (entity instanceof Player) {
            return false;
        }
        var handle = ((CraftEntity) entity).getHandle();
        return handle instanceof Zombie && !handle.getClass().getName().startsWith("net.minecraft.");
    }

    private static double value(LivingEntity entity, Attribute attribute) {
        var instance = entity.getAttribute(attribute);
        return instance == null ? -1.0 : instance.getValue();
    }
}
