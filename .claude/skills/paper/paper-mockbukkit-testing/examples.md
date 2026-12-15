# Paper MockBukkit Testing — Examples

Both examples are complete files and run as tests on Paper 26.3 and 1.21.11. `FailOnUnimplemented` comes from `SKILL.md`.

## Example 1: Test async work that returns to the main thread

**Input:**
```
/homes loads the player's homes from a database asynchronously. Test that the query is off the main thread,
the answer arrives, and a database error gives the player a message.
```

**Output — the service takes the repository as an interface, so the test supplies a fake:**

```java
package com.example.homes;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/** Loads homes off the main thread and answers on it. */
public final class HomeService {

    /** Blocking storage, e.g. JDBC. */
    public interface HomeRepository {
        List<String> findHomes(UUID playerId);
    }

    private final Plugin plugin;
    private final HomeRepository repository;

    public HomeService(Plugin plugin, HomeRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
    }

    public void sendHomes(Player player) {
        UUID playerId = player.getUniqueId();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            Component answer = load(playerId);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player online = plugin.getServer().getPlayer(playerId);      // may have left meanwhile
                if (online != null) {
                    online.sendMessage(answer);
                }
            });
        });
    }

    private Component load(UUID playerId) {
        try {
            List<String> homes = repository.findHomes(playerId);
            return Component.text(homes.isEmpty() ? "You have no homes." : "Homes: " + String.join(", ", homes));
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not load homes of " + playerId, e);
            return Component.text("Homes are unavailable, try again later.");
        }
    }
}
```

```java
package com.example.homes;

import org.mockbukkit.mockbukkit.ServerMock;

import java.time.Duration;
import java.util.function.Supplier;

/** Waits for work that crosses threads: ticks the server until a value appears or the deadline passes. */
public final class Await {

    private static final Duration DEADLINE = Duration.ofSeconds(5);

    private Await() {
    }

    /** Returns the first non-null value. Fails the test after the deadline instead of hanging. */
    public static <T> T value(ServerMock server, Supplier<T> probe) {
        long end = System.nanoTime() + DEADLINE.toNanos();
        while (System.nanoTime() < end) {
            server.getScheduler().performOneTick();
            T value = probe.get();
            if (value != null) {
                return value;
            }
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting", e);
            }
        }
        throw new AssertionError("Nothing happened within " + DEADLINE);
    }
}
```

```java
package com.example.homes;

import com.example.kit.FailOnUnimplemented;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@ExtendWith(FailOnUnimplemented.class)
class HomeServiceTest {

    private ServerMock server;
    private PluginMock plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin("Homes");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void queriesOffTheMainThreadAndAnswers() {
        PlayerMock player = server.addPlayer();
        AtomicReference<Boolean> queriedOnMain = new AtomicReference<>();
        HomeService service = new HomeService(plugin, id -> {
            queriedOnMain.set(Bukkit.isPrimaryThread());
            return List.of("base", "farm");
        });

        service.sendHomes(player);
        assertNull(player.nextComponentMessage());                 // nothing yet: the caller is not blocked

        assertEquals(Component.text("Homes: base, farm"), Await.value(server, player::nextComponentMessage));
        assertEquals(false, queriedOnMain.get());
    }

    @Test
    void tellsThePlayerWhenTheDatabaseFails() {
        PlayerMock player = server.addPlayer();
        HomeService service = new HomeService(plugin, id -> {
            throw new IllegalStateException("database is down");
        });

        service.sendHomes(player);

        assertEquals(Component.text("Homes are unavailable, try again later."),
                Await.value(server, player::nextComponentMessage));
    }
}
```

**Notes:**
- `Await` ticks while it waits, because the second half of the work is a sync task. Waiting without ticking would never see the answer.
- The fake repository is a lambda; no mocking library is needed.
- Had `load` not caught the exception, no answer would arrive and `unmock()` would also throw `AsyncTaskException` with the cause.

---

## Example 2: Test a listener and keep the main class final

**Input:**
```
Nobody without spawn.build may break or place blocks within 16 blocks of spawn. The main class must stay final.
```

**Output — the test never loads the main class; it registers the listener with a mock plugin:**

```java
package com.example.spawn;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;

/** Protects a square around the world spawn. */
public final class SpawnProtection implements Listener {

    private final int radius;

    public SpawnProtection(int radius) {
        this.radius = radius;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        protect(event, event.getPlayer(), event.getBlock());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        protect(event, event.getPlayer(), event.getBlock());
    }

    private void protect(Cancellable event, Player player, Block block) {
        Location spawn = block.getWorld().getSpawnLocation();
        boolean inside = Math.abs(block.getX() - spawn.getBlockX()) <= radius
                && Math.abs(block.getZ() - spawn.getBlockZ()) <= radius;
        if (inside && !player.hasPermission("spawn.build")) {
            event.setCancelled(true);
        }
    }
}
```

```java
package com.example.spawn;

import com.example.kit.FailOnUnimplemented;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.simulate.entity.PlayerSimulation;
import org.mockbukkit.mockbukkit.world.WorldMock;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(FailOnUnimplemented.class)
class SpawnProtectionTest {

    private static final int RADIUS = 16;

    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock player;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        server.getPluginManager().registerEvents(new SpawnProtection(RADIUS), plugin);
        world = server.addSimpleWorld("world");
        world.setSpawnLocation(new Location(world, 100, 64, 100));
        player = server.addPlayer();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @ParameterizedTest(name = "{0},{1} -> {2}")
    @CsvSource({
            "100, 100, STONE",     // at spawn: kept
            "116, 84,  STONE",     // corner, still inside
            "117, 100, AIR",       // one block outside: broken
    })
    void breakingDependsOnTheDistance(int x, int z, Material expected) {
        Block block = world.getBlockAt(x, 64, z);
        block.setType(Material.STONE);

        new PlayerSimulation(player).simulateBlockBreak(block);

        assertEquals(expected, block.getType());
    }

    @Test
    void onlyBuildersMayPlaceAtSpawn() {
        Location spawn = world.getSpawnLocation();
        PlayerSimulation simulation = new PlayerSimulation(player);

        simulation.simulateBlockPlace(Material.STONE, spawn);
        assertEquals(Material.AIR, spawn.getBlock().getType());

        player.addAttachment(plugin, "spawn.build", true);
        simulation.simulateBlockPlace(Material.STONE, spawn);
        assertEquals(Material.STONE, spawn.getBlock().getType());
    }
}
```

**Notes:**
- Asserting the block type proves more than `event.isCancelled()`: it also fails when the listener was never registered.
- Test both sides of every limit (116 and 117); off-by-one errors hide there.
- The main class stays untested here. Its only job should be wiring, which a start on a real server covers.
