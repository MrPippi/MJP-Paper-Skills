---
name: nms-packet-interceptor
description: "透過 Netty ChannelDuplexHandler 注入玩家連線管線，攔截/修改 Clientbound 與 Serverbound 封包 / Intercept and modify packets via Netty pipeline injection"
---

# NMS Packet Interceptor

## Skill Name

`nms-packet-interceptor`

## Purpose

Inject a custom `ChannelDuplexHandler` into the player's Netty connection pipeline to read, modify, or cancel packets as they enter or leave the server. Commonly used for anti-cheat, packet logging, custom protocols, and spoofing information.

### Alternatives

- **Prefer to avoid NMS/Netty**: use PacketEvents (or ProtocolLib) as a soft dependency, see [`paper-packetevents-filter`](../../paper/paper-packetevents-filter/SKILL.md). BlockoSMP and Bydsmp both take this route.
- Either way, follow **fail-open**: when the interceptor errors, let the packet pass through as usual, disable itself, and log only once. Never disconnect or stall the player.

## NMS Version Requirements

- Paper 1.21.11 / 26.3(both versions compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- Netty 4.x(bundled with Paper)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper (see `references/paper-nms-platform.md` §9)

## Triggers

- "封包攔截", "packet intercept", "netty pipeline"
- "channel handler", "封包監聽", "修改封包"
- "packet listener", "anti-cheat packet"

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `package_name` | `com.example.network` | Package of the generated classes |
| `handler_name` | `PacketInterceptor` | Handler class name |
| `manager_name` | `InterceptorManager` | Manager class name |
| `handler_id` | `myplugin_interceptor` | Handler name in the Netty pipeline (must be unique) |

## Outputs

- `PacketFilter.java` — the filter interface your code implements
- `PacketInterceptor.java` — `ChannelDuplexHandler` implementation (unpacks bundles)
- `InterceptorManager.java` — handles injection/removal and switches the filters off when one throws (fail-open)
- `InterceptorListener.java` — Bukkit event listener

## Build Setup

See [`references/paper-nms-platform.md`](references/paper-nms-platform.md). Netty ships with Paper, so no extra dependency is needed.

## Code Template

### `PacketFilter.java`

```java
package com.example.network;

import net.minecraft.network.protocol.Packet;
import org.bukkit.entity.Player;

/** Runs on the Netty IO thread for every packet of one direction: only cheap checks, no world access, no blocking. */
@FunctionalInterface
public interface PacketFilter {

    /** Lets everything through. */
    PacketFilter PASS = (player, packet) -> packet;

    /**
     * Returns the packet unchanged, a replacement of the same direction, or null to cancel it. Packets are shared between players:
     * never modify one, return a new one. {@code player} is only for identification (name, UUID) on this thread.
     */
    Packet<?> filter(Player player, Packet<?> packet);
}
```

### `PacketInterceptor.java`

```java
package com.example.network;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public final class PacketInterceptor extends ChannelDuplexHandler {

    private final Player player;   // kept from the join event: Bukkit.getPlayer is not for the Netty thread
    private final PacketFilter inboundFilter;
    private final PacketFilter outboundFilter;

    public PacketInterceptor(Player player, PacketFilter inboundFilter, PacketFilter outboundFilter) {
        this.player = player;
        this.inboundFilter = inboundFilter;
        this.outboundFilter = outboundFilter;
    }

    /** Serverbound: client -> server. */
    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        Object result = msg instanceof Packet<?> packet ? apply(inboundFilter, packet) : msg;
        if (result != null) {
            super.channelRead(ctx, result);
        }
    }

    /** Clientbound: server -> client. */
    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        Object result = switch (msg) {
            case ClientboundBundlePacket bundle -> filterBundle(bundle);
            case Packet<?> packet -> apply(outboundFilter, packet);
            default -> msg;
        };
        if (result == null) {
            promise.trySuccess();   // a cancelled packet still completes, or its send listener waits forever
            return;
        }
        super.write(ctx, result, promise);
    }

    /**
     * Entity spawns, and whatever else must arrive in one client tick, are sent as one ClientboundBundlePacket; it is split only
     * after this handler. Without unpacking it, a filter never sees ClientboundAddEntityPacket and its metadata/equipment packets.
     */
    @SuppressWarnings("unchecked")
    private Packet<?> filterBundle(ClientboundBundlePacket bundle) {
        List<Packet<? super ClientGamePacketListener>> kept = new ArrayList<>();
        boolean changed = false;
        for (Packet<? super ClientGamePacketListener> packet : bundle.subPackets()) {
            Packet<?> result = apply(outboundFilter, packet);
            changed |= result != packet;
            if (result != null) {
                kept.add((Packet<? super ClientGamePacketListener>) result);
            }
        }
        if (!changed) {
            return bundle;
        }
        return kept.isEmpty() ? null : new ClientboundBundlePacket(kept);
    }

    /** Terminal packets switch the connection to another protocol; dropping or replacing one breaks the connection. */
    private Packet<?> apply(PacketFilter filter, Packet<?> packet) {
        return packet.isTerminal() ? packet : filter.filter(player, packet);
    }
}
```

### `InterceptorManager.java`

```java
package com.example.network;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

@SuppressWarnings("UnstableApiUsage")
public final class InterceptorManager {

    private static final String HANDLER_ID = "myplugin_interceptor";

    private final Logger logger;
    private final PacketFilter inboundFilter;
    private final PacketFilter outboundFilter;
    private final AtomicBoolean failed = new AtomicBoolean();

    /** Use {@link PacketFilter#PASS} for a direction you do not need. */
    public InterceptorManager(Logger logger, PacketFilter inboundFilter, PacketFilter outboundFilter) {
        this.logger = logger;
        this.inboundFilter = failOpen(inboundFilter);
        this.outboundFilter = failOpen(outboundFilter);
    }

    /**
     * An exception leaving the handler drops the packet and can disconnect the player. Instead, the packet passes, all filters of this
     * manager are switched off, and the error is logged once. LinkageError: the packet class changed in this Paper build.
     */
    private PacketFilter failOpen(PacketFilter filter) {
        return (player, packet) -> {
            if (failed.get()) return packet;
            try {
                return filter.filter(player, packet);
            } catch (RuntimeException | LinkageError e) {
                if (failed.compareAndSet(false, true)) {
                    logger.log(Level.SEVERE, "Packet filter failed on " + packet.getClass().getSimpleName() + "; packet filtering is now off", e);
                }
                return packet;
            }
        };
    }

    /** Injects the handler into the pipeline when a player joins. */
    public void inject(Player player) {
        Channel channel = getChannel(player);
        if (channel == null || channel.pipeline().get(HANDLER_ID) != null) return;

        PacketInterceptor interceptor = new PacketInterceptor(player, inboundFilter, outboundFilter);
        // Right before vanilla "packet_handler": inbound packets are already decoded, outbound ones are not yet split or encoded
        channel.pipeline().addBefore("packet_handler", HANDLER_ID, interceptor);
    }

    /** Removes the handler when a player quits. */
    public void uninject(Player player) {
        Channel channel = getChannel(player);
        if (channel == null || channel.pipeline().get(HANDLER_ID) == null) return;
        try {
            channel.pipeline().remove(HANDLER_ID);   // thread-safe: the pipeline synchronizes changes
        } catch (NoSuchElementException alreadyGone) {
            // the connection closed in between and tore down its pipeline
        }
    }

    /** Call in onDisable: a handler left behind keeps running code of the unloaded plugin. */
    public void uninjectAll(Collection<? extends Player> players) {
        players.forEach(this::uninject);
    }

    private Channel getChannel(Player player) {
        ServerPlayer nms = ((CraftPlayer) player).getHandle();
        Connection connection = nms.connection.connection;
        return connection != null ? connection.channel : null;
    }
}
```

### `InterceptorListener.java`

```java
package com.example.network;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class InterceptorListener implements Listener {

    private final InterceptorManager manager;

    public InterceptorListener(InterceptorManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        manager.inject(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        manager.uninject(event.getPlayer());
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/
├── MyNmsPlugin.java
└── network/
    ├── PacketFilter.java
    ├── PacketInterceptor.java
    ├── InterceptorManager.java
    └── InterceptorListener.java
```

## Thread Safety

- ⚠️ `channelRead` and `write` both run on the **Netty IO thread**; do not access `Level`/`Entity` or call blocking IO
- ⚠️ To access world state, use `Bukkit.getScheduler().runTask(plugin, () -> { ... })`
- ⚠️ Do not call synchronous Bukkit APIs such as `player.teleport()` inside filter functions
- ✅ Adding and removing handlers is thread-safe in Netty; check `pipeline().get(HANDLER_ID)` first and tolerate a connection that closes in between
- ⚠️ Remove all handlers in `onDisable` with `uninjectAll(getServer().getOnlinePlayers())`
- See [`references/nms-threading.md`](references/nms-threading.md)

## Fallback

| Error | Cause | Solution |
|------|------|------|
| `NoSuchElementException: packet_handler` | The Netty pipeline handler name changed | Check `Connection.java` for the matching Paper version |
| Login, configuration and the first play packets are never seen | They are sent before `PlayerJoinEvent`, at any priority | Use PacketEvents/ProtocolLib for those, or register a listener with `ChannelInitializeListenerHolder` (Paper server internals), which runs when the connection opens |
| Filter never sees `ClientboundAddEntityPacket` | Entity spawns are sent inside `ClientboundBundlePacket` | Unpack the bundle (`filterBundle`) |
| Packets go missing or the player is disconnected after a filter error | The exception left the pipeline handler | Fail open: pass the packet, switch the filter off, log once (`failOpen`) |
| Players are kicked for chat validation after a chat packet was dropped | Signed chat messages form a chain; the client counts the dropped one, the server does not | Never cancel `ServerboundChatPacket`; cancel `AsyncChatEvent` (examples.md, Example 2) |
| Handler causes lag | Blocking operations inside the filter function | Move blocking work to an async task; keep the filter to lightweight checks |
| `IllegalStateException: Handler already added` | Duplicate injection | Check before every inject: `pipeline().get(HANDLER_ID)` |
| `ClosedChannelException` on server shutdown | The pipeline is already closed during shutdown | Ignore the error, or uninject all players first in `onDisable` |
