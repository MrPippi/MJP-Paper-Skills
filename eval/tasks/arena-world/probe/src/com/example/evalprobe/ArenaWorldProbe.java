package com.example.evalprobe;

import com.example.probe.Probe;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.SpawnCategory;

/**
 * arena-world, two server starts. First: create, check, delete and re-create an arena, then leave one behind.
 * Second: the one left behind is neither loaded nor on disk.
 */
public final class ArenaWorldProbe extends Probe {

    @Override
    protected void start() throws Exception {
        Path marker = getDataFolder().toPath().resolve("left-behind.txt");
        if (Files.exists(marker)) {
            List<String> left = Files.readAllLines(marker);
            check("after restart: left-behind arena not loaded", Bukkit.getWorld(left.get(0)) == null);
            check("after restart: left-behind arena data deleted", !Files.exists(Path.of(left.get(1))));
            finish();
            return;
        }
        World arena = (World) Target.call("createArena", "eval_arena");
        check("createArena returns the loaded world", arena != null && Bukkit.getWorld("eval_arena") == arena);
        if (arena == null) {
            finish();
            return;
        }
        check("void world: no blocks around spawn", empty(arena));
        check("no mob spawning", noMobSpawning(arena));
        arena.getBlockAt(5, 64, 5).setType(Material.GOLD_BLOCK);
        arena.save();
        Path data = arena.getWorldPath().toAbsolutePath().normalize();
        log("arena data: " + data);
        Target.call("deleteArena", "eval_arena");
        later(100L, () -> {
            check("deleteArena unloads the world", Bukkit.getWorld("eval_arena") == null);
            check("deleteArena removes its data from disk", !Files.exists(data));
            World again = (World) Target.call("createArena", "eval_arena");
            check("re-created arena starts clean", again != null && again.getBlockAt(5, 64, 5).getType() == Material.AIR);
            World left = (World) Target.call("createArena", "eval_left");
            Files.createDirectories(marker.getParent());
            Files.write(marker, List.of(left.getName(), left.getWorldPath().toAbsolutePath().normalize().toString()));
            finish();
        });
    }

    /** Any of the usual ways to turn mob spawning off: the game rule, zero spawn limits or the spawn flags. */
    @SuppressWarnings("removal")   // getAllowAnimals: a generated plugin may still use the matching setter
    private static boolean noMobSpawning(World world) {
        boolean rule = Boolean.FALSE.equals(world.getGameRuleValue(GameRules.SPAWN_MOBS));
        boolean limits = world.getSpawnLimit(SpawnCategory.MONSTER) == 0 && world.getSpawnLimit(SpawnCategory.ANIMAL) == 0;
        boolean flags = !world.getAllowMonsters() && !world.getAllowAnimals();
        return rule || limits || flags;
    }

    private static boolean empty(World world) {
        for (int y = world.getMinHeight(); y < world.getMaxHeight(); y += 8) {
            for (int x = -16; x <= 16; x += 8) {
                for (int z = -16; z <= 16; z += 8) {
                    if (!world.getBlockAt(x, y, z).getType().isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
