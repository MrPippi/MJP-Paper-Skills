package com.example.probe.guard;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.entity.ai.MobGoals;
import com.example.guard.Guards;
import com.example.guard.escort.FollowPlayerGoal;
import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Husk;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mob;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.entity.Zombie;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * paper-mob-goals (template and example classes in this jar) on a stone platform next to a simulated player. The second
 * start checks what survives a restart.
 */
public final class GuardProbe extends Probe {

    /** A polled result that may throw. */
    @FunctionalInterface
    private interface Outcome {
        void accept(boolean reached) throws Exception;
    }

    private static final double RADIUS = 8;
    private static final int HALF = 20;

    private Guards guards;
    private World world;
    private Location center;
    private TestClient client;
    private Path marker;

    /** Counts how often the server calls it; always active. */
    private final class CountingGoal implements Goal<Mob> {
        private final GoalKey<Mob> key = countingKey();
        private int ticks;
        private boolean stopped;

        @Override
        public boolean shouldActivate() {
            return true;
        }

        @Override
        public void tick() {
            ticks++;
        }

        @Override
        public void stop() {
            stopped = true;
        }

        @Override
        public GoalKey<Mob> getKey() {
            return key;
        }

        @Override
        public EnumSet<GoalType> getTypes() {
            return EnumSet.of(GoalType.UNKNOWN_BEHAVIOR);
        }
    }

    private GoalKey<Mob> countingKey() {
        return GoalKey.of(Mob.class, new NamespacedKey(this, "counting"));
    }

    @Override
    protected void start() throws Exception {
        guards = new Guards(this, RADIUS);
        getServer().getPluginManager().registerEvents(guards, this);
        guards.installLoaded();
        world = getServer().getWorlds().get(0);
        world.setTime(18000);
        world.setSpawnLimit(SpawnCategory.MONSTER, 0);       // a natural monster on the platform is a valid target for the guards
        Location spawn = world.getSpawnLocation();
        center = new Location(world, spawn.getBlockX() + 0.5, 200, spawn.getBlockZ() + 0.5);
        marker = getDataFolder().toPath().resolve("restarted");
        if (Files.exists(marker)) {
            center.getChunk().addPluginChunkTicket(this);
            later(40L, this::afterRestart);
            return;
        }
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                center.clone().add(x, -1, z).getBlock().setType(Material.STONE, false);
            }
        }
        client = TestClient.join(center, "Visitor");
        later(10L, this::installed);
    }

    private void installed() {
        MobGoals goals = getServer().getMobGoals();
        Mob guard = guards.spawn(center.clone().add(3, 0, 0), Husk.class);
        check("a spawned guard has its goals", guards.hasGoals(guard));
        check("only the plugin's target goal is left", goals.getAllGoals(guard, GoalType.TARGET).size() == 1);
        check("vanilla movement goals are kept", goals.getAllGoals(guard, GoalType.MOVE).size() > 1);
        Set<String> withoutGoals = mobsWithoutGoals(goals);
        log("mobs without any goal: " + withoutGoals);
        check("a villager has no goals (brain), a zombie has", withoutGoals.contains("villager") && !withoutGoals.contains("zombie"));

        CountingGoal counting = new CountingGoal();
        goals.addGoal(guard, 0, counting);
        int spawnTick = getServer().getCurrentTick();
        waitFor(() -> counting.ticks > 0, 400, started -> {
            // Counted in ticks of the mob: on a slow machine its chunk starts ticking entities later than the server ticks
            log("the goal started " + (getServer().getCurrentTick() - spawnTick) + " server ticks after the spawn, chunk " + guard.getChunk().getLoadLevel());
            int livedBefore = guard.getTicksLived();
            counting.ticks = 0;
            waitFor(() -> guard.getTicksLived() - livedBefore >= 40, 400, measured -> {
                int lived = guard.getTicksLived() - livedBefore;
                log("goal tick() calls in " + lived + " ticks of the mob: " + counting.ticks);
                check("tick() runs every second tick", measured && Math.abs(counting.ticks - lived / 2) <= 1);
                goals.removeGoal(guard, counting.getKey());
                check("removing a running goal calls stop()", counting.stopped && !goals.hasGoal(guard, counting.getKey()));
                check("the player next to the guard is ignored", guard.getTarget() == null && client.player().getHealth() == 20);
                returnToPost(guard);
            });
        });
    }

    /** Created but never added to the world, so nothing is announced or left behind. */
    private Set<String> mobsWithoutGoals(MobGoals goals) {
        Set<String> result = new TreeSet<>();
        for (EntityType type : EntityType.values()) {
            Class<?> entityClass = type.getEntityClass();
            if (entityClass != null && Mob.class.isAssignableFrom(entityClass) && type.isSpawnable()
                    && goals.getAllGoals((Mob) world.createEntity(center, entityClass.asSubclass(Mob.class))).isEmpty()) {
                result.add(type.getKey().getKey());
            }
        }
        return result;
    }

    private void returnToPost(Mob guard) {
        Location post = center.clone().add(3, 0, 0);
        guard.teleport(center.clone().add(-12, 0, 0));
        waitFor(() -> guard.getLocation().distance(post) < 4, 400, returned -> {
            log("distance to the post after walking: " + guard.getLocation().distance(post));
            check("a guard far from its post walks back", returned);
            attack(guard);
        });
    }

    private void attack(Mob guard) {
        Zombie intruder = world.spawn(center.clone().add(0, 0, 5), Zombie.class, z -> {
            z.setAI(false);
            z.setAdult();
            z.getEquipment().clear();
        });
        double full = intruder.getAttribute(Attribute.MAX_HEALTH).getValue();
        waitFor(() -> intruder.getHealth() < full, 400, hurt -> {
            check("the guard attacks a monster near its post", hurt && intruder.equals(guard.getTarget()));
            Mob second = guards.spawn(center.clone().add(4, 0, 1), Husk.class);
            intruder.remove();
            later(40L, () -> {
                log("targets: " + guard.getTarget() + ", " + second.getTarget() + "; mobs nearby: " + center.getNearbyEntitiesByType(Mob.class, 40));
                check("the target is dropped with the monster, and guards do not fight each other",
                        guard.getTarget() == null && second.getTarget() == null);
                second.remove();
                escort(guard);
            });
        });
    }

    private void escort(Mob guard) {
        IronGolem golem = FollowPlayerGoal.summon(this, client.player(), 20L * 60);
        getServer().getMobGoals().removeAllGoals(golem, GoalType.TARGET);      // golems attack husks, also the guard
        golem.teleport(center.clone().add(14, 0, 0));
        waitFor(() -> golem.getLocation().distance(client.player().getLocation()) < 5, 400, near -> {
            check("the escort walks to its player", near);
            golem.remove();
            otherWorld(guard);
        });
    }

    private void otherWorld(Mob guard) {
        MobGoals goals = getServer().getMobGoals();
        Mob plain = world.spawn(center, Husk.class);
        goals.addGoal(plain, 0, new CountingGoal());
        Mob traveller = guards.spawn(center, Husk.class);
        World nether = getServer().getWorlds().get(1);
        Location there = new Location(nether, 0.5, 200, 0.5);
        there.getChunk().addPluginChunkTicket(this);
        UUID plainId = plain.getUniqueId();
        UUID travellerId = traveller.getUniqueId();
        plain.teleport(there);
        traveller.teleport(there);
        later(5L, () -> {
            Mob plainThere = (Mob) nether.getEntity(plainId);
            Mob travellerThere = (Mob) nether.getEntity(travellerId);
            check("changing the world drops added goals", plainThere != null && !goals.hasGoal(plainThere, countingKey()));
            check("a guard has its goals again in the other world", travellerThere != null && guards.hasGoals(travellerThere));
            disable(guard);
        });
    }

    private void disable(Mob guard) throws Exception {
        MobGoals goals = getServer().getMobGoals();
        guards.uninstallLoaded();
        check("uninstall removes the plugin's goals", !guards.hasGoals(guard));
        guards.installLoaded();
        guards.installLoaded();
        check("installing twice adds each goal once", guards.hasGoals(guard) && goals.getAllGoals(guard, GoalType.TARGET).size() == 1);

        Mob control = world.spawn(center.clone().add(0, 0, 2), Husk.class, h -> {
            h.setRemoveWhenFarAway(false);
            h.setPersistent(true);
        });
        goals.addGoal(control, 0, new CountingGoal());
        Files.createDirectories(marker.getParent());
        Files.write(marker, List.of(guard.getUniqueId().toString(), control.getUniqueId().toString()));
        client.quit();
        finish();
    }

    private void afterRestart() throws Exception {
        List<String> ids = Files.readAllLines(marker);
        Mob guard = (Mob) Bukkit.getEntity(UUID.fromString(ids.get(0)));
        Mob control = (Mob) Bukkit.getEntity(UUID.fromString(ids.get(1)));
        check("restart: goals of an untagged mob are gone", control != null && !getServer().getMobGoals().hasGoal(control, countingKey()));
        check("restart: the guard has its goals again", guard != null && guards.hasGoals(guard));
        finish();
    }

    /** Polls every 10 ticks until {@code condition} holds or {@code limit} ticks have passed. */
    private void waitFor(BooleanSupplier condition, int limit, Outcome then) {
        later(10L, () -> {
            boolean reached = condition.getAsBoolean();
            if (reached || limit <= 0) {
                then.accept(reached);
            } else {
                waitFor(condition, limit - 10, then);
            }
        });
    }
}
