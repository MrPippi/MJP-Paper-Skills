---
name: paper-mockbukkit-testing
description: "用 JUnit 與 MockBukkit 測試 Paper 插件，不必開伺服器：載入插件、模擬玩家進服、指令、箱子 GUI 點擊、推進 tick、權限、PDC、可控時鐘；主類別不可為 final、未實作 API 會讓測試被跳過卻顯示成功的防護，1.21.11 與 26.3 對應的版本 / Test Paper plugins with JUnit and MockBukkit, no server needed: load the plugin, simulate joins, commands, chest GUI clicks, ticks, permissions, PDC and a controllable clock; non-final main class, a guard against unimplemented APIs that silently skip tests, matching artifacts for 1.21.11 and 26.3"
---

# Paper MockBukkit Testing

## Skill Name

`paper-mockbukkit-testing`

## Purpose

MockBukkit replaces the Bukkit server with an in-memory one, so plugin code runs inside a JUnit test: enable the plugin, add a player, run a command, click a menu, advance 40 ticks, check the result. A suite takes seconds and needs no EULA, no port and no client.

It is a re-implementation, not the real server. Pick the cheapest test that can fail for the right reason:

| Code under test | Test with |
|------|------|
| Rules, math, parsing, cooldowns (no `org.bukkit`) | Plain JUnit. Keep as much logic as possible here |
| Event handlers, commands, menus, schedulers, permissions, PDC | MockBukkit (this skill) |
| NMS, packets, data packs, registries filled by a bootstrapper, world generation, physics, real tick timing | A real Paper server; MockBukkit has none of it |

Four behaviors cause most of the confusion (all reproduced on both versions):

| Behavior | Consequence |
|------|------|
| `MockBukkit.load` generates a **subclass** of the main class | A `final` main class fails with `Cannot subclass primitive, array or final types`. Drop `final` on the main class only |
| The subclass is what gets scanned for `@EventHandler` | Non-`public` handler methods **in the main class** are never registered, with no error. Handlers in separate listener classes are unaffected |
| An unimplemented API throws `UnimplementedOperationException`, a JUnit *aborted* exception | The test is reported as **skipped and the build stays green**. `FailOnUnimplemented` below turns it into a failure |
| Exceptions in handlers, commands and sync tasks are rethrown into the test | Good: the test fails where a real server would only log the error |

## Paper Version Requirements

| Paper | Artifact | Java |
|------|------|------|
| 26.3 (build 277) | `org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1` | 25 |
| 1.21.11 | `org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.116.3` (there is no `v1.21.11` artifact) | 21 |

- The template and the examples are **executed** on both versions, not only compiled, with the same source
- MockBukkit does not bring `paper-api`: declare it for tests with exactly the version the plugin compiles against, and upgrade both together. Older `mockbukkit-v26.3` releases failed to start on newer 26.3 builds
- JUnit 6 (`junit-bom:6.1.3`): both artifacts are built against the JUnit 6 API, so do not pair them with a JUnit 5 engine
- **Spigot**: MockBukkit 4 mocks the Paper API; a plugin compiled against `spigot-api` still needs `paper-api` on the test classpath

## Triggers

- 「插件測試」「unit test plugin」「MockBukkit」「JUnit 測試 Paper」「ServerMock」「PlayerMock」
- 「模擬玩家」「simulate player」「測試 GUI 點擊」「測試指令」「測試排程器」「performTicks」
- 「測試被跳過」「UnimplementedOperationException」「Cannot subclass final types」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `main_class` | `KitPlugin` | Plugin to load; must not be `final` |
| `behaviors` | claim once per day, menu click cancelled, reminder after 40 ticks | What the tests must prove |
| `time_source` | `Clock` constructor parameter | How tests control wall-clock time |

## Outputs

Plugin (`src/main/java`):

- `ClaimPolicy.java` — the cooldown rule, no Bukkit
- `KitService.java` — claims: cooldown in the player's PDC, free-slot check, items
- `KitMenu.java` — chest menu with a claim button
- `KitListener.java` — menu clicks, join reminder
- `KitPlugin.java` — non-final main class, injectable `Clock`, `/kit`

Tests (`src/test/java`):

- `ClaimPolicyTest.java` — plain JUnit
- `MutableClock.java` — a clock the test moves forward
- `FailOnUnimplemented.java` — JUnit extension: unimplemented APIs fail instead of skipping
- `KitPluginTest.java` — the loaded plugin: commands, clicks, ticks, permissions, reconnect

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md) for the base build. Add the test dependencies:

```groovy
def paperVersion = '26.3.build.277-stable'                                          // 1.21.11: '1.21.11-R0.1-SNAPSHOT'

dependencies {
    compileOnly "io.papermc.paper:paper-api:${paperVersion}"

    testImplementation "io.papermc.paper:paper-api:${paperVersion}"                 // same version as compileOnly
    testImplementation 'org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1'         // 1.21.11: 'mockbukkit-v1.21:4.116.3'
    testImplementation platform('org.junit:junit-bom:6.1.3')
    testImplementation 'org.junit.jupiter:junit-jupiter'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}

tasks.named('test') {
    useJUnitPlatform()
    testLogging { events 'failed', 'skipped' }                                      // skipped tests are easy to miss
}
```

`src/main/resources/plugin.yml` (`paper-plugin.yml` is found too; the descriptor whose `main` is the loaded class is used):

```yaml
name: Kits
version: '1.0.0'
main: com.example.kit.KitPlugin
api-version: '26.3'
permissions:
  kit.use:
    default: true
  kit.admin:
    default: op
```

If no descriptor matches, MockBukkit invents one from the class name instead of failing, so assert the plugin name once.

## Code Template

### `ClaimPolicy.java`

```java
package com.example.kit;

import java.time.Duration;
import java.time.Instant;

/** How often a kit may be claimed. No Bukkit types, so it is tested with plain JUnit. */
public record ClaimPolicy(Duration cooldown) {

    public ClaimPolicy {
        if (cooldown.isNegative() || cooldown.isZero()) {
            throw new IllegalArgumentException("cooldown must be positive: " + cooldown);
        }
    }

    /** Time left until the next claim; zero when it is allowed now. `lastClaim` is null when never claimed. */
    public Duration remaining(Instant lastClaim, Instant now) {
        if (lastClaim == null) {
            return Duration.ZERO;
        }
        Duration left = Duration.between(now, lastClaim.plus(cooldown));
        return left.isNegative() ? Duration.ZERO : left;
    }
}
```

### `KitService.java`

```java
package com.example.kit;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Gives the daily kit. The last claim is stored on the player, so it survives restarts. */
public final class KitService {

    public enum Result { CLAIMED, ON_COOLDOWN, INVENTORY_FULL }

    private final NamespacedKey lastClaimKey;
    private final ClaimPolicy policy;
    private final Clock clock;

    public KitService(Plugin plugin, ClaimPolicy policy, Clock clock) {
        this.lastClaimKey = new NamespacedKey(plugin, "last_claim");
        this.policy = Objects.requireNonNull(policy, "policy");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public Result claim(Player player) {
        if (!remaining(player).isZero()) {
            return Result.ON_COOLDOWN;
        }
        List<ItemStack> items = items();
        if (freeSlots(player) < items.size()) {
            return Result.INVENTORY_FULL;               // checked first: a refused claim must not start the cooldown
        }
        player.getInventory().addItem(items.toArray(ItemStack[]::new));
        player.getPersistentDataContainer().set(lastClaimKey, PersistentDataType.LONG, clock.millis());
        return Result.CLAIMED;
    }

    public Duration remaining(Player player) {
        Long last = player.getPersistentDataContainer().get(lastClaimKey, PersistentDataType.LONG);
        return policy.remaining(last == null ? null : Instant.ofEpochMilli(last), clock.instant());
    }

    public void reset(Player player) {
        player.getPersistentDataContainer().remove(lastClaimKey);
    }

    private static List<ItemStack> items() {
        return List.of(ItemStack.of(Material.IRON_SWORD), ItemStack.of(Material.BREAD, 16));
    }

    /** Main inventory and hotbar only: the storage contents leave out armor and the off hand. */
    private static long freeSlots(Player player) {
        return Arrays.stream(player.getInventory().getStorageContents())
                .filter(item -> item == null || item.isEmpty())
                .count();
    }
}
```

### `KitMenu.java`

```java
package com.example.kit;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** One claim button. The holder identifies the menu in click events. */
public final class KitMenu implements InventoryHolder {

    public static final int CLAIM_SLOT = 13;

    private final Inventory inventory;

    public KitMenu() {
        this.inventory = Bukkit.createInventory(this, 27, Component.text("Daily kit"));
        ItemStack button = ItemStack.of(Material.CHEST);
        button.editMeta(meta -> meta.displayName(Component.text("Claim")));
        inventory.setItem(CLAIM_SLOT, button);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
```

### `KitListener.java`

```java
package com.example.kit;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/** Kept out of the main class: this one can stay final, and tests can register it on its own. */
public final class KitListener implements Listener {

    public static final long REMINDER_DELAY_TICKS = 40L;

    private final Plugin plugin;
    private final KitService kits;

    public KitListener(Plugin plugin, KitService kits) {
        this.plugin = plugin;
        this.kits = kits;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        player.getScheduler().runDelayed(plugin, task -> {
            if (kits.remaining(player).isZero()) {
                player.sendMessage(Component.text("Your daily kit is ready: /kit"));
            }
        }, null, REMINDER_DELAY_TICKS);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof KitMenu)) {
            return;
        }
        event.setCancelled(true);
        if (event.getRawSlot() == KitMenu.CLAIM_SLOT && event.getWhoClicked() instanceof Player player) {
            player.sendMessage(message(kits.claim(player)));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof KitMenu) {
            event.setCancelled(true);
        }
    }

    private static Component message(KitService.Result result) {
        return Component.text(switch (result) {
            case CLAIMED -> "Kit claimed.";
            case ON_COOLDOWN -> "You already claimed your kit today.";
            case INVENTORY_FULL -> "Make room in your inventory first.";
        });
    }
}
```

### `KitPlugin.java`

```java
package com.example.kit;

import com.mojang.brigadier.Command;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Clock;
import java.time.Duration;
import java.util.function.Consumer;

/** Not final: MockBukkit.load() creates a subclass of the main class. */
public class KitPlugin extends JavaPlugin {

    private final Clock clock;

    /** Used by the server. */
    public KitPlugin() {
        this(Clock.systemUTC());
    }

    /** Used by tests: MockBukkit.load(KitPlugin.class, clock). Must be public or protected. */
    protected KitPlugin(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void onEnable() {
        KitService kits = new KitService(this, new ClaimPolicy(Duration.ofHours(24)), clock);
        getServer().getPluginManager().registerEvents(new KitListener(this, kits), this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> event.registrar().register(
                Commands.literal("kit")
                        .requires(source -> source.getSender().hasPermission("kit.use"))
                        .executes(forPlayer(player -> player.openInventory(new KitMenu().getInventory())))
                        .then(Commands.literal("reset")
                                .requires(source -> source.getSender().hasPermission("kit.admin"))
                                .executes(forPlayer(player -> {
                                    kits.reset(player);
                                    player.sendMessage(Component.text("Kit cooldown reset."));
                                })))
                        .build()));
    }

    @Override
    public void onDisable() {
        // The click listener goes away with the plugin, so close the menus that are still open (MockBukkit's unmock() runs this)
        for (Player player : getServer().getOnlinePlayers()) {
            Inventory top = player.getOpenInventory().getTopInventory();
            if (top != null && top.getHolder() instanceof KitMenu) {
                player.closeInventory();
            }
        }
    }

    private static Command<CommandSourceStack> forPlayer(Consumer<Player> action) {
        return context -> {
            if (!(context.getSource().getSender() instanceof Player player)) {
                context.getSource().getSender().sendMessage(Component.text("Players only."));
                return 0;
            }
            action.accept(player);
            return Command.SINGLE_SUCCESS;
        };
    }
}
```

### `ClaimPolicyTest.java`

```java
package com.example.kit;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** No MockBukkit: the rule has no Bukkit types. */
class ClaimPolicyTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private final ClaimPolicy policy = new ClaimPolicy(Duration.ofHours(24));

    @Test
    void firstClaimIsAllowed() {
        assertEquals(Duration.ZERO, policy.remaining(null, NOW));
    }

    @Test
    void reportsTheTimeLeft() {
        assertEquals(Duration.ofHours(23), policy.remaining(NOW.minus(Duration.ofHours(1)), NOW));
    }

    @Test
    void isAllowedExactlyWhenTheCooldownEnds() {
        assertEquals(Duration.ZERO, policy.remaining(NOW.minus(Duration.ofHours(24)), NOW));
    }

    @Test
    void rejectsAZeroCooldown() {
        assertThrows(IllegalArgumentException.class, () -> new ClaimPolicy(Duration.ZERO));
    }
}
```

### `MutableClock.java`

```java
package com.example.kit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Wall-clock time under the test's control. Server ticks do not move it: performTicks and advance are separate. */
public final class MutableClock extends Clock {

    private Instant now = Instant.parse("2026-01-01T12:00:00Z");

    public void advance(Duration amount) {
        now = now.plus(amount);
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
```

### `FailOnUnimplemented.java`

```java
package com.example.kit;

import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.LifecycleMethodExecutionExceptionHandler;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;
import org.mockbukkit.mockbukkit.exception.UnimplementedOperationException;

/**
 * MockBukkit aborts a test that reaches an API it does not implement; JUnit reports that as skipped and the
 * build passes. This makes it a failure that names the missing method.
 */
public final class FailOnUnimplemented implements TestExecutionExceptionHandler, LifecycleMethodExecutionExceptionHandler {

    @Override
    public void handleTestExecutionException(ExtensionContext context, Throwable thrown) throws Throwable {
        throw translate(thrown);
    }

    @Override
    public void handleBeforeEachMethodExecutionException(ExtensionContext context, Throwable thrown) throws Throwable {
        throw translate(thrown);
    }

    @Override
    public void handleAfterEachMethodExecutionException(ExtensionContext context, Throwable thrown) throws Throwable {
        throw translate(thrown);
    }

    private static Throwable translate(Throwable thrown) {
        if (!(thrown instanceof UnimplementedOperationException)) {
            return thrown;
        }
        StackTraceElement[] trace = thrown.getStackTrace();
        String where = trace.length == 0 ? "an API" : trace[0].getClassName() + "#" + trace[0].getMethodName();
        return new AssertionError("MockBukkit does not implement " + where, thrown);
    }
}
```

### `KitPluginTest.java`

```java
package com.example.kit;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.simulate.entity.PlayerSimulation;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(FailOnUnimplemented.class)
class KitPluginTest {

    private final MutableClock clock = new MutableClock();
    private ServerMock server;
    private KitPlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();                          // always before anything touches Bukkit
        plugin = MockBukkit.load(KitPlugin.class, clock);    // runs onEnable
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();                                 // runs onDisable and rethrows async task errors
    }

    @Test
    void usesTheRealDescriptor() {
        assertTrue(plugin.isEnabled());
        assertEquals("Kits", plugin.getName());
    }

    @Test
    void clickingTheButtonGivesTheKit() {
        PlayerMock player = server.addPlayer();

        InventoryClickEvent click = clickClaim(player);

        assertTrue(click.isCancelled());
        assertTrue(player.getInventory().contains(Material.IRON_SWORD));
        assertTrue(player.getInventory().contains(Material.BREAD, 16));
        assertEquals(Component.text("Kit claimed."), player.nextComponentMessage());
    }

    @Test
    void secondClaimWaitsForTheCooldown() {
        PlayerMock player = server.addPlayer();
        clickClaim(player);
        player.getInventory().clear();

        clock.advance(Duration.ofHours(23));
        clickClaim(player);
        assertFalse(player.getInventory().contains(Material.BREAD));

        clock.advance(Duration.ofHours(1));
        clickClaim(player);
        assertTrue(player.getInventory().contains(Material.BREAD));
    }

    @Test
    void fullInventoryDoesNotStartTheCooldown() {
        PlayerMock player = server.addPlayer();
        for (int slot = 0; slot < 36; slot++) {
            player.getInventory().setItem(slot, ItemStack.of(Material.STONE, 64));
        }
        clickClaim(player);
        assertEquals(Component.text("Make room in your inventory first."), player.nextComponentMessage());

        player.getInventory().clear();
        clickClaim(player);
        assertEquals(Component.text("Kit claimed."), player.nextComponentMessage());
    }

    @Test
    void cooldownSurvivesAReconnect() {
        PlayerMock player = server.addPlayer();
        clickClaim(player);
        assertTrue(player.disconnect());
        assertTrue(player.reconnect());
        player.getInventory().clear();

        clickClaim(player);

        assertFalse(player.getInventory().contains(Material.BREAD));
    }

    @Test
    void remindsAfterTheDelay() {
        PlayerMock player = server.addPlayer();              // fires PlayerJoinEvent

        server.getScheduler().performTicks(KitListener.REMINDER_DELAY_TICKS - 1);
        assertNull(player.nextComponentMessage());

        server.getScheduler().performTicks(1);
        assertEquals(Component.text("Your daily kit is ready: /kit"), player.nextComponentMessage());
    }

    @Test
    void resetNeedsTheAdminPermission() {
        PlayerMock player = server.addPlayer();
        Component done = Component.text("Kit cooldown reset.");

        player.performCommand("kit reset");
        assertNotEquals(done, player.nextComponentMessage());

        player.addAttachment(plugin, "kit.admin", true);     // setOp(true) would grant every permission
        player.performCommand("kit reset");
        assertEquals(done, player.nextComponentMessage());
    }

    /** Opens the menu through the real command, then clicks the button. */
    private static InventoryClickEvent clickClaim(PlayerMock player) {
        assertTrue(player.performCommand("kit"));
        assertInstanceOf(KitMenu.class, player.getOpenInventory().getTopInventory().getHolder());
        return new PlayerSimulation(player).simulateInventoryClick(KitMenu.CLAIM_SLOT);
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/kit/
├── ClaimPolicy.java          <- rule without Bukkit
├── KitService.java           <- claims, PDC, items
├── KitMenu.java              <- InventoryHolder menu
├── KitListener.java          <- final listener, outside the main class
└── KitPlugin.java            <- non-final, Clock constructor for tests
src/main/resources/plugin.yml
src/test/java/com/example/kit/
├── ClaimPolicyTest.java      <- plain JUnit
├── MutableClock.java
├── FailOnUnimplemented.java  <- shared by every MockBukkit test class
└── KitPluginTest.java
```

## Thread Safety

- The thread that called `MockBukkit.mock()` is the main thread. Nothing ticks on its own: sync, delayed, repeating, entity and global-region tasks run only inside `server.getScheduler().performTicks(n)`
- Async tasks really run on other threads. Wait for the effect with a deadline, ticking while waiting (examples.md, Example 1). `waitAsyncTasksFinished()` is a blunt tool: it cancels repeating tasks and runs every delayed task, however far away, before it returns
- An exception in an async task does not stop the test; `MockBukkit.unmock()` rethrows it as `AsyncTaskException`. Keep `unmock()` in `@AfterEach` so it is never lost
- The server is a static singleton: do not enable JUnit parallel execution for MockBukkit tests. Use Gradle `maxParallelForks` (separate JVMs) instead
- See [`references/paper-threading.md`](references/paper-threading.md)

### Key Techniques

| Topic | Approach |
|------|------|
| Keep the main class `final` | Do not load it: `MockBukkit.createMockPlugin()` gives a `Plugin` for constructing and registering your listeners and services (examples.md, Example 2) |
| Inject test doubles | Extra arguments of `MockBukkit.load(Main.class, args...)` go to a matching `public` or `protected` constructor |
| Read what a player saw | `nextComponentMessage()`, `nextActionBar()`; they return `null` when there is nothing left |
| Player actions | `new PlayerSimulation(player)`: `simulateInventoryClick`, `simulateBlockBreak`, `simulateBlockPlace`, `simulatePlayerMove`, `simulateSneak`; the same methods on `PlayerMock` are deprecated for removal |
| Events fired by your code | `server.getPluginManager().assertEventFired(MyEvent.class, event -> ...)` |
| Permissions | `player.addAttachment(plugin, "node", true)`; `setOp(true)` hides missing permission checks |
| Worlds | `server.addSimpleWorld("name")`, in memory |

### Not implemented or different (checked on both versions)

| API | In MockBukkit |
|------|------|
| `teleportAsync`, `getChunkAtAsync`, `LivingEntity#rayTraceBlocks`, `Bukkit#getAdvancement`, `setResourcePack` | Throw `UnimplementedOperationException`. Put the call behind a small interface and test the decision around it; plain `teleport` works |
| `Inventory#getHolder(false)` | Throws on 1.21.11 (`mockbukkit-v1.21`), works on 26.3; `getHolder()` works on both |
| `addItem` / `firstEmpty` when the 36 storage slots are full | Go on into the armor slots, so `addItem` reports no leftovers; Paper stops at the storage slots. Check space with `getStorageContents()` |
| `EntityScheduler` retired callback | Not called after `disconnect()`; the task itself still runs |
| Bootstrapper (`PluginBootstrap`), and with it bundled data packs and `RegistryEvents` | Never run; only the main class is loaded |

## Fallback

| Error | Cause | Fix |
|------|------|------|
| `Cannot subclass primitive, array or final types` | Main class is `final` | Remove `final` from the main class, or use `createMockPlugin()` |
| Handler in the main class never runs | The method is not `public` | Make it `public`, or move it to its own listener class |
| Build is green but tests did not run | Tests skipped by `UnimplementedOperationException` | `@ExtendWith(FailOnUnimplemented.class)` on every MockBukkit test class |
| `IllegalStateException: Already mocking` | A previous test did not reach its `unmock()` | Call `unmock()` in `@AfterEach`, never at the end of the test body |
| `IllegalStateException: Cannot register lifecycle event handlers` | Commands registered from the test, after `onEnable` | Register them in `onEnable` of a loaded plugin |
| Loading with constructor arguments fails | The constructor is private or package-private, or its types do not match | Make it `protected` |
| Plugin name is the class name | No descriptor on the test classpath has a `main` equal to the loaded class | Fix `main`, or check that `processResources` produced the file |
| Registry errors in `MockBukkit.mock()` | `paper-api` is newer than this MockBukkit release supports | Upgrade MockBukkit, or pin `paper-api` to a build it supports |
| Delayed message never arrives | No ticks performed | `performTicks(delay)` |
| Passes here, fails on the server | MockBukkit differs from Paper (table above) | Keep one smoke test on a real server for the risky paths |
