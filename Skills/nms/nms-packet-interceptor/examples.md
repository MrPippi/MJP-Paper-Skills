# examples — nms-packet-interceptor

## Example 1: Log all packets (for debugging)

**Input:**
```
package_name: com.example.debug
handler_name: PacketInterceptor
manager_name: InterceptorManager
handler_id: debug_packet_logger
```

**Usage:**
```java
// In onEnable()
InterceptorManager manager = new InterceptorManager(getLogger(),
    (player, inbound) -> {
        // Serverbound: packet sent by the client
        getLogger().fine("[IN ] " + player.getName() + " → " + inbound.getClass().getSimpleName());
        return inbound;
    },
    (player, outbound) -> {
        // Clientbound: packet sent by the server
        getLogger().fine("[OUT] " + player.getName() + " ← " + outbound.getClass().getSimpleName());
        return outbound;
    }
);
Bukkit.getPluginManager().registerEvents(new InterceptorListener(manager), this);

// Manually inject for players already online (reload scenario)
Bukkit.getOnlinePlayers().forEach(manager::inject);

// In onDisable()
manager.uninjectAll(Bukkit.getOnlinePlayers());
```

---

## Example 2: When not to intercept packets (mute system)

**Input:**
```
package_name: com.example.mute
```

Do not drop `ServerboundChatPacket`. Signed messages form a chain and carry acknowledgements: the client counts the dropped message, the
server never saw it, and the player can be disconnected later because the next message does not validate. Cancel the event instead.

**Output — MuteListener.java (Paper API only):**
```java
package com.example.mute;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MuteListener implements Listener {

    private final Set<UUID> muted = ConcurrentHashMap.newKeySet();   // AsyncChatEvent is not on the main thread

    public void setMuted(UUID player, boolean mute) {
        if (mute) {
            muted.add(player);
        } else {
            muted.remove(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (muted.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("You have been muted", NamedTextColor.RED));
        }
    }
}
```

Commands such as `/msg` do not go through this event; block those in `PlayerCommandPreprocessEvent` if a mute should cover them.

---

## Example 3: Modify a Clientbound Scoreboard packet (hide a specific score)

**Input:**
```
package_name: com.example.hidden
handler_name: PacketInterceptor
manager_name: InterceptorManager
handler_id: hidden_score
```

**Usage:**
```java
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;

InterceptorManager manager = new InterceptorManager(plugin.getLogger(),
    PacketFilter.PASS, // inbound not handled
    (player, packet) -> {
        if (packet instanceof ClientboundSetScorePacket scorePacket) {
            // Hide a specific player's score
            if (scorePacket.owner().equals("[HIDDEN]")) {
                return null; // do not let the player see this entry
            }
        }
        return packet;
    }
);
```

---

## Example 4: Swing rate limiting (anti-cheat)

**Input:**
```
package_name: com.example.anticheat
handler_name: PacketInterceptor
manager_name: InterceptorManager
handler_id: rate_limit
```

**Usage: detect an excessive arm-swing (left-click) packet rate per time window. 26.3 replaced `ServerboundSwingPacket` with `ServerboundPunchPacket`, which carries no hand (the server handles it as a main-hand punch):**
```java
import net.minecraft.network.protocol.game.ServerboundPunchPacket; // @1.21.11: import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

Map<UUID, Deque<Long>> swingTimes = new ConcurrentHashMap<>();
long WINDOW_MS = 1000L;
int MAX_SWINGS = 20;

InterceptorManager manager = new InterceptorManager(plugin.getLogger(),
    (player, packet) -> {
        if (packet instanceof ServerboundPunchPacket) { // @1.21.11: if (packet instanceof ServerboundSwingPacket) {
            Deque<Long> times = swingTimes.computeIfAbsent(
                player.getUniqueId(), k -> new ConcurrentLinkedDeque<>());
            long now = System.currentTimeMillis();
            times.add(now);
            for (Long oldest = times.peekFirst(); oldest != null && now - oldest > WINDOW_MS; oldest = times.peekFirst()) {
                times.pollFirst();
            }

            if (times.size() > MAX_SWINGS) {
                // Trigger the anti-cheat action (safe call from async)
                Bukkit.getScheduler().runTask(plugin, () ->
                    player.kick(Component.text("Auto-Clicker detected")));
                return null;
            }
        }
        return packet;
    },
    PacketFilter.PASS
);
```
