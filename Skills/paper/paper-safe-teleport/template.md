# Paper Safe Teleport — Code Template

Full, compile-verified source for [`SKILL.md`](SKILL.md). The base package is `com.example.teleport`; rename it to your `base_package`. Rules, thread safety and the fallback table are in `SKILL.md`.

## `SafeLocationRules.java`

```java
package com.example.teleport;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Stateless safe-location checks. <b>Call only on the main thread and only when the chunk is loaded</b>
 * (call {@code getChunkAtAsync} first, then come here after the future completes).
 */
public final class SafeLocationRules {

    /** Feet (y+1), head (y+2), headroom (y+3). */
    private static final int HEADROOM = 3;
    /** Feet and head only: enough for a spot the player chose, e.g. a home in a two-block-high basement. */
    private static final int BODY = 2;
    /** The Nether bedrock roof sits at logicalHeight-5 to -1; the highest floor is logicalHeight-8, so the three blocks above stay below the bedrock layer. */
    private static final int CEILING_CLEARANCE = 8;
    private static final int CHUNK_SHIFT = 4;
    private static final double CENTER_OFFSET = 0.5;

    private static final Set<Material> HAZARDS = Set.of(
        Material.LAVA, Material.WATER, Material.FIRE, Material.SOUL_FIRE,
        Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.MAGMA_BLOCK,
        Material.POWDER_SNOW, Material.CACTUS, Material.SWEET_BERRY_BUSH,
        Material.POINTED_DRIPSTONE, Material.WITHER_ROSE, Material.COBWEB,
        Material.BUBBLE_COLUMN, Material.NETHER_PORTAL, Material.END_PORTAL);

    private SafeLocationRules() {}

    /** Finds a safe landing spot in the (x, z) column; returns the feet position (block center). Returns empty if the chunk is not loaded, the spot is unsafe, or it is outside the border. */
    public static Optional<Location> evaluate(World world, int x, int z) {
        if (!world.isChunkLoaded(x >> CHUNK_SHIFT, z >> CHUNK_SHIFT)) {
            return Optional.empty();
        }
        OptionalInt floorY = world.hasCeiling() ? scanBelowCeiling(world, x, z) : surfaceFloor(world, x, z);
        if (floorY.isEmpty()) {
            return Optional.empty();
        }
        Location feet = new Location(world, x + CENTER_OFFSET, floorY.getAsInt() + 1, z + CENTER_OFFSET);
        return world.getWorldBorder().isInside(feet) ? Optional.of(feet) : Optional.empty();
    }

    /**
     * Checks one exact height instead of looking for the surface: for spots a player chose (homes, waypoints), which may be in a
     * cave, a basement or on an upper floor. {@code feetY} is the block the feet are in. Returns the feet position (block center).
     */
    public static Optional<Location> evaluateAt(World world, int x, int feetY, int z) {
        int floorY = feetY - 1;
        if (!world.isChunkLoaded(x >> CHUNK_SHIFT, z >> CHUNK_SHIFT)
                || floorY < world.getMinHeight() || feetY + 1 >= world.getMaxHeight()
                || !safeColumn(world, x, floorY, z, BODY)) {
            return Optional.empty();
        }
        Location feet = new Location(world, x + CENTER_OFFSET, feetY, z + CENTER_OFFSET);
        return world.getWorldBorder().isInside(feet) ? Optional.of(feet) : Optional.empty();
    }

    /** Finds the nearest safe landing spot around center, from near to far (square rings), always on the surface: center's Y is ignored; only looks at loaded chunks. */
    public static Optional<Location> findNearby(World world, Location center, int radius) {
        int cx = center.getBlockX();
        int cz = center.getBlockZ();
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    Optional<Location> found = evaluate(world, cx + dx, cz + dz);
                    if (found.isPresent()) return found;
                }
            }
        }
        return Optional.empty();
    }

    private static OptionalInt surfaceFloor(World world, int x, int z) {
        int y = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES).getY();
        if (y <= world.getMinHeight() || y + HEADROOM >= world.getMaxHeight()) {
            return OptionalInt.empty(); // Void or at the world height limit
        }
        return safeColumn(world, x, y, z, HEADROOM) ? OptionalInt.of(y) : OptionalInt.empty();
    }

    private static OptionalInt scanBelowCeiling(World world, int x, int z) {
        int top = Math.min(world.getLogicalHeight() - CEILING_CLEARANCE, world.getMaxHeight() - HEADROOM - 1);
        for (int y = top; y > world.getMinHeight(); y--) {
            if (safeColumn(world, x, y, z, HEADROOM)) {
                return OptionalInt.of(y);
            }
        }
        return OptionalInt.empty();
    }

    private static boolean safeColumn(World world, int x, int y, int z, int height) {
        Block floor = world.getBlockAt(x, y, z);
        Material floorType = floor.getType();
        if (!floorType.isSolid() || floor.isLiquid() || HAZARDS.contains(floorType) || Tag.LEAVES.isTagged(floorType)) {
            return false;
        }
        for (int i = 1; i <= height; i++) {
            Block above = world.getBlockAt(x, y + i, z);
            // Passable does not mean safe: FIRE and SWEET_BERRY_BUSH have no collision box, so check the hazard list separately
            if (!above.isPassable() || above.isLiquid() || HAZARDS.contains(above.getType())) {
                return false;
            }
        }
        return true;
    }
}
```

## `SafeSpotFinder.java`

```java
package com.example.teleport;

import org.bukkit.Location;
import org.bukkit.World;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.random.RandomGenerator;

/**
 * Async spot search with an attempt cap: random (x, z) -> {@code getChunkAtAsync} (future completes on the main thread) -> check on the main thread.
 * Stateless; the random source is injected (tests can supply a fixed seed).
 */
public final class SafeSpotFinder {

    private static final int CHUNK_SHIFT = 4;

    private final RandomGenerator rng;

    public SafeSpotFinder(RandomGenerator rng) {
        this.rng = rng;
    }

    /** Searches the ring [minRadius, maxRadius] around spawn; returns empty after maxAttempts attempts (the future never completes exceptionally). */
    public CompletableFuture<Optional<Location>> find(World world, int minRadius, int maxRadius, int maxAttempts) {
        return attempt(world, minRadius, maxRadius, maxAttempts, 0);
    }

    private CompletableFuture<Optional<Location>> attempt(World world, int minR, int maxR, int max, int n) {
        if (n >= max) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Location spawn = world.getSpawnLocation();
        double angle = rng.nextDouble(0, Math.PI * 2);
        double dist = rng.nextDouble(minR, Math.max(minR + 1, maxR));
        int x = spawn.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
        int z = spawn.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);

        return world.getChunkAtAsync(x >> CHUNK_SHIFT, z >> CHUNK_SHIFT)
            .handle((chunk, err) -> {
                if (err != null || chunk == null) {
                    return Optional.<Location>empty();
                }
                return SafeLocationRules.evaluate(world, x, z); // Already on the main thread here
            })
            .thenCompose(found -> found.isPresent()
                ? CompletableFuture.completedFuture(found)
                : attempt(world, minR, maxR, max, n + 1));
    }
}
```

## `TeleportGuard.java`

```java
package com.example.teleport;

import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

/**
 * Pre-teleport gate: returns a denial reason (MiniMessage string); empty means allowed.
 * Checked before warmup starts, after the search completes, and before {@code teleportAsync}, since a combat tag can appear during warmup.
 */
@FunctionalInterface
public interface TeleportGuard {

    Optional<String> denyReason(Player player);

    /** Combat status source; implemented by the paper-combat-tag service (see that skill). */
    @FunctionalInterface
    interface CombatStatus {
        boolean isTagged(UUID playerId);
    }

    static TeleportGuard allowAll() {
        return player -> Optional.empty();
    }

    /** Blocks teleporting while in combat. */
    static TeleportGuard blockWhileTagged(CombatStatus status) {
        return player -> status.isTagged(player.getUniqueId())
            ? Optional.of("<red>You cannot teleport while in combat.")
            : Optional.empty();
    }

    /** Applies in order; the first denial reason wins. */
    default TeleportGuard and(TeleportGuard other) {
        return player -> {
            Optional<String> mine = denyReason(player);
            return mine.isPresent() ? mine : other.denyReason(player);
        };
    }
}
```

## `TeleportCooldowns.java`

```java
package com.example.teleport;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cooldown: keyed by UUID, stores the timestamp of the last successful teleport (epoch millis).
 * Storing a timestamp instead of a countdown means it can be restored after a restart and needs no per-tick decrement. The Clock is injected for testing.
 */
public final class TeleportCooldowns {

    private final Clock clock;
    private final Map<UUID, Long> lastUsedMillis;

    public TeleportCooldowns(Clock clock, Map<UUID, Long> restored) {
        this.clock = clock;
        this.lastUsedMillis = new ConcurrentHashMap<>(restored);
    }

    /** Remaining cooldown; returns {@link Duration#ZERO} if it has ended or there is no record. */
    public Duration remaining(UUID playerId, Duration cooldown) {
        Long last = lastUsedMillis.get(playerId);
        if (last == null) return Duration.ZERO;
        Duration left = cooldown.minusMillis(clock.millis() - last);
        return left.isNegative() ? Duration.ZERO : left;
    }

    /** Call only after a successful teleport; a failure must not consume the player's cooldown. */
    public void mark(UUID playerId) {
        lastUsedMillis.put(playerId, clock.millis());
    }

    /** Immutable snapshot for persistence (e.g. writing to a file in onDisable). */
    public Map<UUID, Long> snapshot() {
        return Map.copyOf(lastUsedMillis);
    }
}
```

## `TeleportSettings.java`

```java
package com.example.teleport;

import java.time.Duration;

/** Immutable config; invalid values fail immediately at construction. */
public record TeleportSettings(
    int warmupTicks,
    Duration cooldown,
    int minRadius,
    int maxRadius,
    int maxAttempts,
    double moveToleranceBlocks
) {
    public TeleportSettings {
        if (warmupTicks < 0) throw new IllegalArgumentException("warmupTicks must be >= 0");
        if (cooldown.isNegative()) throw new IllegalArgumentException("cooldown must be >= 0");
        if (minRadius < 0 || maxRadius <= minRadius) throw new IllegalArgumentException("need 0 <= minRadius < maxRadius");
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts must be >= 1");
        if (moveToleranceBlocks < 0) throw new IllegalArgumentException("moveToleranceBlocks must be >= 0");
    }
}
```

## `SafeSpotPool.java`

```java
package com.example.teleport;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Pre-found spot pool for a single world; use on the main thread only.
 *
 * <ul>
 *   <li>Step-wise refill: run only one search at a time and wait {@code STEP_DELAY_TICKS} after it completes before the next, so the tick budget is never used up at once</li>
 *   <li>Single use: {@link #take} removes the spot from the pool before re-validating, so the same spot can never be given to two players (not even in the same tick)</li>
 *   <li>Each pooled spot's chunk holds a plugin chunk ticket, so the chunk is always loaded on take and re-validation never reads from disk; the ticket is released on the next tick after the spot is taken</li>
 *   <li>Generation counter: search results that return after {@link #close} are discarded</li>
 * </ul>
 */
public final class SafeSpotPool {

    private static final long STEP_DELAY_TICKS = 20L;
    private static final long RETRY_DELAY_TICKS = 200L;
    private static final int CHUNK_SHIFT = 4;

    private record PooledSpot(int x, int z) {
        int chunkX() { return x >> CHUNK_SHIFT; }
        int chunkZ() { return z >> CHUNK_SHIFT; }
    }

    private final Plugin plugin;
    private final SafeSpotFinder finder;
    private final UUID worldId;
    private final TeleportSettings settings;
    private final int capacity;
    private final Deque<PooledSpot> spots = new ArrayDeque<>();
    private boolean refilling;
    private boolean closed;
    private long generation;

    public SafeSpotPool(Plugin plugin, SafeSpotFinder finder, UUID worldId, TeleportSettings settings, int capacity) {
        this.plugin = plugin;
        this.finder = finder;
        this.worldId = worldId;
        this.settings = settings;
        this.capacity = Math.max(0, capacity);
    }

    /** A pool with capacity 0: never yields a spot and never refills; used for "no pool". */
    public static SafeSpotPool disabled(Plugin plugin, SafeSpotFinder finder, TeleportSettings settings) {
        return new SafeSpotPool(plugin, finder, new UUID(0L, 0L), settings, 0);
    }

    public void start() {
        refill();
    }

    /** Takes a re-validated spot; returns empty if the pool is empty or every spot is stale. Triggers a refill either way. */
    public Optional<Location> take(World world) {
        requireMainThread();
        Optional<Location> result = Optional.empty();
        if (!closed && world.getUID().equals(worldId)) {
            while (result.isEmpty() && !spots.isEmpty()) {
                PooledSpot spot = spots.pollFirst();   // Remove from the pool first -> single use
                releaseNextTick(spot);
                result = SafeLocationRules.evaluate(world, spot.x(), spot.z()); // The terrain may have been rebuilt
            }
        }
        refill();
        return result;
    }

    public void close() {
        requireMainThread();
        closed = true;
        generation++;
        List<PooledSpot> held = List.copyOf(spots);
        spots.clear();
        World world = plugin.getServer().getWorld(worldId);
        if (world != null) {
            // Release only this pool's tickets; removePluginChunkTickets would also drop tickets the plugin holds for other features
            for (PooledSpot spot : held) {
                world.removePluginChunkTicket(spot.chunkX(), spot.chunkZ(), plugin);
            }
        }
    }

    private void refill() {
        World world = plugin.getServer().getWorld(worldId);
        if (closed || refilling || world == null || spots.size() >= capacity) {
            return;
        }
        refilling = true;
        long g = generation;
        finder.find(world, settings.minRadius(), settings.maxRadius(), settings.maxAttempts())
            .whenComplete((found, err) -> onMain(() -> onFound(g, found, err)));
    }

    private void onFound(long g, Optional<Location> found, Throwable err) {
        if (closed || g != generation) return;
        refilling = false;
        World world = plugin.getServer().getWorld(worldId);
        boolean added = false;
        if (err == null && found != null && found.isPresent() && world != null) {
            PooledSpot spot = new PooledSpot(found.get().getBlockX(), found.get().getBlockZ());
            if (!holdsChunk(spot.chunkX(), spot.chunkZ())) { // Do not store two spots in the same chunk, so two players do not land together
                world.addPluginChunkTicket(spot.chunkX(), spot.chunkZ(), plugin);
                spots.addLast(spot);
                added = true;
            }
        }
        scheduleNext(added ? STEP_DELAY_TICKS : RETRY_DELAY_TICKS);
    }

    private void scheduleNext(long delay) {
        if (spots.size() >= capacity) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, this::refill, delay);
    }

    /** Release the ticket on the next tick, since the player has not arrived at the moment of taking. Skip the release if the pool still holds a spot in the same chunk. */
    private void releaseNextTick(PooledSpot spot) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (holdsChunk(spot.chunkX(), spot.chunkZ())) return; // also runs after close(), so a spot taken just before close does not leak its ticket
            World world = plugin.getServer().getWorld(worldId);
            if (world != null) {
                world.removePluginChunkTicket(spot.chunkX(), spot.chunkZ(), plugin);
            }
        });
    }

    private boolean holdsChunk(int chunkX, int chunkZ) {
        return spots.stream().anyMatch(s -> s.chunkX() == chunkX && s.chunkZ() == chunkZ);
    }

    private void onMain(Runnable body) {
        if (!plugin.isEnabled()) return;
        if (plugin.getServer().isPrimaryThread()) {
            body.run();
        } else {
            plugin.getServer().getScheduler().runTask(plugin, body);
        }
    }

    private void requireMainThread() {
        if (!plugin.getServer().isPrimaryThread()) {
            throw new IllegalStateException("SafeSpotPool must be used on the main thread");
        }
    }
}
```

## `SafeTeleportService.java`

```java
package com.example.teleport;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Warmup -> search (pool first) -> re-validate -> teleportAsync -> finish. Call on the main thread only.
 *
 * <p>Re-validates after every async stage: the player is still online, the gate (combat) still allows it, and the player's world matches the one at request time.
 * The cooldown is recorded only after a successful teleport, so until then an accepted request blocks further ones:
 * otherwise a player could start one search (several chunk generations) per command while the first is still running.
 */
public final class SafeTeleportService {

    public static final String BYPASS_PERMISSION = "teleport.bypass.cooldown";

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final long TICKS_PER_SECOND = 20L;

    private record Warmup(Location origin, BukkitTask task) {}

    /** One accepted request, from the command until it succeeds, fails or is cancelled. Compared by identity. */
    private static final class Request {
        private final UUID playerId;
        private final UUID targetWorldId;
        private final UUID originWorldId;

        private Request(UUID playerId, UUID targetWorldId, UUID originWorldId) {
            this.playerId = playerId;
            this.targetWorldId = targetWorldId;
            this.originWorldId = originWorldId;
        }
    }

    private final Plugin plugin;
    private final TeleportSettings settings;
    private final TeleportGuard guard;
    private final TeleportCooldowns cooldowns;
    private final SafeSpotFinder finder;
    private final SafeSpotPool pool;
    private final Map<UUID, Warmup> warmups = new HashMap<>();
    private final Map<UUID, Request> active = new HashMap<>();

    public SafeTeleportService(Plugin plugin, TeleportSettings settings, TeleportGuard guard,
                               TeleportCooldowns cooldowns, SafeSpotFinder finder, SafeSpotPool pool) {
        this.plugin = plugin;
        this.settings = settings;
        this.guard = guard;
        this.cooldowns = cooldowns;
        this.finder = finder;
        this.pool = pool;
    }

    /** Randomly teleports to the target world. */
    public void requestRandom(Player player, World target) {
        UUID id = player.getUniqueId();
        Optional<String> denied = guard.denyReason(player);
        if (denied.isPresent()) {
            player.sendMessage(MM.deserialize(denied.get()));
            return;
        }
        if (active.containsKey(id)) {
            player.sendMessage(MM.deserialize("<red>You are already waiting to teleport."));
            return;
        }
        Duration left = cooldowns.remaining(id, settings.cooldown());
        if (!left.isZero() && !player.hasPermission(BYPASS_PERMISSION)) {
            player.sendMessage(MM.deserialize("<red>Please wait <seconds>s before teleporting again.",
                Placeholder.unparsed("seconds", Long.toString(left.toSeconds() + 1))));
            return;
        }
        Request request = new Request(id, target.getUID(), player.getWorld().getUID());
        active.put(id, request);
        if (settings.warmupTicks() == 0) {
            stage(request, () -> search(request));
            return;
        }
        player.sendMessage(MM.deserialize("<yellow>Teleporting in <seconds>s. Do not move!",
            Placeholder.unparsed("seconds", Long.toString(settings.warmupTicks() / TICKS_PER_SECOND))));
        BukkitTask task = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            warmups.remove(id);
            stage(request, () -> search(request));
        }, settings.warmupTicks());
        warmups.put(id, new Warmup(player.getLocation().clone(), task));
    }

    /** Called by {@link WarmupListener}: cancels the warmup if the player moves beyond the allowed range from the origin. */
    public void cancelIfMoved(Player player, Location to) {
        Warmup warmup = warmups.get(player.getUniqueId());
        if (warmup == null) return;
        Location origin = warmup.origin();
        boolean sameWorld = origin.getWorld() != null && origin.getWorld().equals(to.getWorld());
        double tolerance = settings.moveToleranceBlocks();
        if (sameWorld && origin.distanceSquared(to) <= tolerance * tolerance) return;
        cancel(player.getUniqueId());
        player.sendMessage(MM.deserialize("<red>Teleport cancelled because you moved."));
    }

    /** Drops the player's request at any stage; a search that is still running is ignored when it returns. */
    public void cancel(UUID playerId) {
        active.remove(playerId);
        Warmup warmup = warmups.remove(playerId);
        if (warmup != null) warmup.task().cancel();
    }

    public void shutdown() {
        warmups.values().forEach(w -> w.task().cancel());
        warmups.clear();
        active.clear();
    }

    private void search(Request request) {
        Player player = plugin.getServer().getPlayer(request.playerId);
        World world = plugin.getServer().getWorld(request.targetWorldId);
        if (player == null || world == null || !stillAllowed(player, request.originWorldId)) {
            release(request);
            return;
        }

        player.sendMessage(MM.deserialize("<gray>Searching for a safe location..."));
        Optional<Location> pooled = pool.take(world);
        if (pooled.isPresent()) {
            arrive(request, pooled.get());
            return;
        }
        finder.find(world, settings.minRadius(), settings.maxRadius(), settings.maxAttempts())
            .whenComplete((found, err) -> onMain(() -> stage(request, () -> {
                if (err != null) {
                    plugin.getLogger().log(Level.WARNING, "Safe spot search failed", err);
                }
                if (err != null || found.isEmpty()) {
                    Player p = plugin.getServer().getPlayer(request.playerId);
                    if (release(request) && p != null) {
                        p.sendMessage(MM.deserialize("<red>Could not find a safe location. Please try again."));
                    }
                    return;
                }
                arrive(request, found.get());
            })));
    }

    private void arrive(Request request, Location spot) {
        if (active.get(request.playerId) != request) return;   // cancelled meanwhile (e.g. the player quit and rejoined)
        Player player = plugin.getServer().getPlayer(request.playerId);
        World world = spot.getWorld();
        if (player == null || world == null || !stillAllowed(player, request.originWorldId)) {
            release(request);
            return;
        }

        // A few ticks may have passed since the search; check again before teleporting
        Optional<Location> verified = SafeLocationRules.evaluate(world, spot.getBlockX(), spot.getBlockZ());
        if (verified.isEmpty()) {
            release(request);
            player.sendMessage(MM.deserialize("<red>That location is no longer safe. Please try again."));
            return;
        }
        player.teleportAsync(verified.get(), TeleportCause.PLUGIN)
            .whenComplete((ok, err) -> onMain(() -> finish(request, ok, err)));
    }

    private void finish(Request request, Boolean ok, Throwable err) {
        release(request);
        UUID id = request.playerId;
        if (err != null) {
            plugin.getLogger().log(Level.WARNING, "teleportAsync failed", err);
        }
        Player player = plugin.getServer().getPlayer(id);
        if (player == null) return;
        if (err == null && Boolean.TRUE.equals(ok)) {
            cooldowns.mark(id);
            player.sendMessage(MM.deserialize("<green>Teleported!"));
        } else {
            player.sendMessage(MM.deserialize("<red>Teleport failed. Please try again."));
        }
    }

    /** Runs one stage; an exception (e.g. from a custom guard) also ends the request. */
    private void stage(Request request, Runnable body) {
        try {
            body.run();
        } catch (RuntimeException e) {
            release(request);
            plugin.getLogger().log(Level.SEVERE, "Teleport request failed", e);
        }
    }

    /** Every way a request can end goes through here, or the player could never teleport again. False if it was already over. */
    private boolean release(Request request) {
        return active.remove(request.playerId, request);
    }

    /** Called after every async stage: online, gate allows, world unchanged. */
    private boolean stillAllowed(Player player, UUID originWorldId) {
        if (!player.isOnline()) return false;
        Optional<String> denied = guard.denyReason(player);
        if (denied.isPresent()) {
            player.sendMessage(MM.deserialize(denied.get()));
            return false;
        }
        if (!player.getWorld().getUID().equals(originWorldId)) {
            player.sendMessage(MM.deserialize("<red>Teleport cancelled because you changed worlds."));
            return false;
        }
        return true;
    }

    private void onMain(Runnable body) {
        if (!plugin.isEnabled()) return;
        if (plugin.getServer().isPrimaryThread()) {
            body.run();
        } else {
            plugin.getServer().getScheduler().runTask(plugin, body);
        }
    }
}
```

## `WarmupListener.java`

```java
package com.example.teleport;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class WarmupListener implements Listener {

    private final SafeTeleportService service;

    public WarmupListener(SafeTeleportService service) {
        this.service = service;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) return; // Turning the head is not movement, and this also saves per-tick computation
        service.cancelIfMoved(event.getPlayer(), event.getTo());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        service.cancel(event.getPlayer().getUniqueId());
    }
}
```
