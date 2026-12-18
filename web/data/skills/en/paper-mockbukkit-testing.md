# Paper MockBukkit Testing

## Purpose

MockBukkit replaces the Bukkit server with an in-memory one, so plugin code runs inside a JUnit test: enable the plugin, add a player, run a command, click a menu, advance 40 ticks, check the result. It takes seconds and needs no EULA, no port and no client.

It is a re-implementation, not the real server. Pick the cheapest test for the code at hand:

| Code under test | Test with |
|------|------|
| Rules, math, parsing, cooldowns (no `org.bukkit`) | Plain JUnit; keep as much logic as possible here |
| Event handlers, commands, menus, schedulers, permissions, PDC | MockBukkit (this skill) |
| NMS, packets, data packs, bootstrapper registrations, world generation, physics | A real Paper server |

The four behaviors that cause most of the confusion (reproduced on both versions):

| Behavior | Consequence |
|------|------|
| `MockBukkit.load` generates a **subclass** of the main class | A `final` main class fails at once; drop `final` on the main class only |
| That subclass is what gets scanned for `@EventHandler` | Non-`public` handlers **in the main class** are never registered, with no error; separate listener classes are unaffected |
| An unimplemented API throws `UnimplementedOperationException` | JUnit reports the test as **skipped and the build stays green**; `FailOnUnimplemented` turns it into a failure |
| Exceptions in handlers, commands and sync tasks are rethrown into the test | The test fails where a real server would only log the error |

---

## Platform Requirements

| Paper | Artifact | Java |
|------|------|------|
| 26.3 (build 277) | `org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1` | 25 |
| 1.21.11 | `org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.116.3` (there is no `v1.21.11` artifact) | 21 |

- The tests of the template and the examples are **executed** on both versions, not only compiled, from the same source
- MockBukkit does not bring `paper-api`: declare it with the version the plugin compiles against, and upgrade both together
- Use JUnit 6 (`junit-bom:6.1.3`), not a JUnit 5 engine

---

## Generated Code

### build.gradle

```groovy
dependencies {
    testImplementation 'io.papermc.paper:paper-api:26.3.build.277-stable'      // same version as compileOnly
    testImplementation 'org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1'    // 1.21.11: mockbukkit-v1.21:4.116.3
    testImplementation platform('org.junit:junit-bom:6.1.3')
    testImplementation 'org.junit.jupiter:junit-jupiter'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}
```

### KitPluginTest.java

```java
@ExtendWith(FailOnUnimplemented.class)
class KitPluginTest {

    private final MutableClock clock = new MutableClock();
    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(KitPlugin.class, clock);    // extra arguments go to the protected constructor
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();                        // also rethrows errors of async tasks
    }

    @Test
    void secondClaimWaitsForTheCooldown() {
        PlayerMock player = server.addPlayer();
        clickClaim(player);
        player.getInventory().clear();

        clock.advance(Duration.ofHours(23));
        clickClaim(player);
        assertFalse(player.getInventory().contains(Material.BREAD));
    }
}
```

---

## Rules

- The main class must not be `final`; to keep it `final`, do not load it and register listeners and services with `MockBukkit.createMockPlugin()`
- Put `@ExtendWith(FailOnUnimplemented.class)` on every MockBukkit test class
- Always call `unmock()` in `@AfterEach`
- Scheduled tasks run only inside `server.getScheduler().performTicks(n)`; wait for async work with a deadline while ticking
- Control time with an injected `Clock`; ticks do not move it
- Simulate player actions with `PlayerSimulation`; the same methods on `PlayerMock` are deprecated for removal
- Grant permissions one by one with `addAttachment`; `setOp(true)` hides missing permission checks
- `teleportAsync`, `getChunkAtAsync`, `getAdvancement` and `setResourcePack` are not implemented: put them behind a small interface and test the decision around them
- With a full inventory, MockBukkit's `addItem` goes on into the armor slots (Paper does not); check space with `getStorageContents()`
- Keep one smoke test on a real server for the risky paths
