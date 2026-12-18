# NMS Packet Interceptor

## Purpose

Inject a custom `ChannelDuplexHandler` into the player's Netty connection pipeline to read, modify, or cancel packets as they enter or leave the server. Commonly used for anti-cheat, packet logging, and custom communication protocols.

---

## Alternatives

If you would rather not touch NMS / Netty, use the PacketEvents or ProtocolLib soft dependency instead: see `paper-packetevents-filter`. Either way, fail open: on error, let the packet pass through as usual, disable yourself, and log only once.

---

## Platform Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with trailing `// @1.21.11:` comments)
- Paperweight userdev 2.0.0-beta.24+
- Netty 4.x (bundled with Paper)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper

---

## Generated Code

### PacketInterceptor.java (ChannelDuplexHandler)

```java
// Clientbound (server -> client)
@Override
public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
    Object result = switch (msg) {
        case ClientboundBundlePacket bundle -> filterBundle(bundle);   // entity spawns arrive inside a bundle; filter its packets one by one
        case Packet<?> packet -> apply(outboundFilter, packet);
        default -> msg;
    };
    if (result == null) {
        promise.trySuccess();   // a cancelled packet still completes its promise
        return;
    }
    super.write(ctx, result, promise);
}
```

### InterceptorManager.java

```java
new InterceptorManager(getLogger(), PacketFilter.PASS, (player, packet) -> packet);   // if the filter throws: the packet passes, filtering is switched off, one log entry

// Inject (PlayerJoinEvent LOWEST)
channel.pipeline().addBefore("packet_handler", HANDLER_ID, interceptor);

// Remove (PlayerQuitEvent, onDisable)
manager.uninject(player);
manager.uninjectAll(getServer().getOnlinePlayers());
```

---

## Rules

- A filter never sees a separate `ClientboundAddEntityPacket`: an entity spawn is one `ClientboundBundlePacket`, which the template unpacks and rebuilds
- Do not cancel `ServerboundChatPacket`: signed chat is a chain, and a missing message later fails validation and disconnects the player; to mute, cancel `AsyncChatEvent`
- Terminal packets (`isTerminal()`, they switch the protocol) always pass
- Packets before `PlayerJoinEvent` (login, configuration) are not visible; use PacketEvents if you need them
- Runtime-verified on Paper 26.3 and 1.21.11: packets inside bundles are visible, a failing filter does not disconnect the player, a cancelled packet completes its promise

---

## Thread Safety

- `channelRead` / `write` both run on the Netty IO thread
- To access Entity/World, switch back to the main thread with `Bukkit.getScheduler().runTask()`
- Adding and removing handlers is thread-safe in Netty; the connection may close at the same time, so tolerate a handler that is already gone
