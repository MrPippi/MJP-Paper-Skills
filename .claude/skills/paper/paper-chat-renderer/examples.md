# Paper Chat Renderer — Examples

## Example 1: Mute with message purge

**Input:**
```
/mute <player> <minutes> should also remove that player's last messages from everyone's chat
```

**Output — remember signatures of delivered messages, delete them on mute:**

```java
import com.example.chat.ChatState;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.chat.SignedMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps the signatures of each player's last messages so a moderator can remove them from every client. */
final class ChatPurge implements Listener {

    private static final int KEEP = 20;

    private final ChatState state;
    private final Map<UUID, Deque<SignedMessage.Signature>> recent = new ConcurrentHashMap<>();

    ChatPurge(ChatState state) {
        this.state = state;
    }

    /** MONITOR + ignoreCancelled: only messages that were actually sent. Async chat pool. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        SignedMessage message = event.signedMessage();
        if (!message.canDelete()) {
            return; // unsigned (offline mode, enforce-secure-profile: false): clients cannot be told to remove it
        }
        Deque<SignedMessage.Signature> deque = recent.computeIfAbsent(event.getPlayer().getUniqueId(), k -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(message.signature());
            while (deque.size() > KEEP) {
                deque.removeFirst();
            }
        }
    }

    /** Called from the /mute command. Returns how many messages were removed. */
    int muteAndPurge(Player target, Duration duration) {
        state.mute(target.getUniqueId(), duration);
        Deque<SignedMessage.Signature> deque = recent.remove(target.getUniqueId());
        if (deque == null) {
            return 0;
        }
        List<SignedMessage.Signature> signatures;
        synchronized (deque) {
            signatures = List.copyOf(deque);
        }
        // Server is a ForwardingAudience: this sends the delete packet to every online player.
        signatures.forEach(signature -> Bukkit.getServer().deleteMessage(signature));
        return signatures.size();
    }
}
```

Notes:

- Messages are removed only from clients that are online now; a player who joins later never had them
- A client keeps a limited chat history; very old lines may already be gone and the delete is a no-op
- If `canDelete()` is false for everyone, the server is not receiving signed chat (offline mode or `enforce-secure-profile: false`); tell moderators that purge is unavailable instead of silently doing nothing

## Example 2: Local chat with a position snapshot

**Input:**
```
normal chat only reaches players within 100 blocks in the same world; messages starting with ! go to everyone
```

**Output — positions are written on each player's own thread and read from the chat pool:**

```java
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class LocalChat implements Listener {

    private static final double RADIUS = 100;
    private static final String GLOBAL_PREFIX = "!";
    private static final Position FAR_AWAY = new Position(new UUID(0, 0), 0, 0, 0);

    /** Immutable, so the chat pool can read it safely. */
    private record Position(UUID world, double x, double y, double z) {
        static Position of(Location location) {
            return new Position(location.getWorld().getUID(), location.getX(), location.getY(), location.getZ());
        }

        boolean near(Position other) {
            double dx = x - other.x, dy = y - other.y, dz = z - other.z;
            return world.equals(other.world) && dx * dx + dy * dy + dz * dz <= RADIUS * RADIUS;
        }
    }

    private final Plugin plugin;
    private final Map<UUID, Position> positions = new ConcurrentHashMap<>();

    LocalChat(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Call once from onEnable: players already online (/reload, late load) never fire PlayerJoinEvent. */
    void trackOnlinePlayers() {
        plugin.getServer().getOnlinePlayers().forEach(this::track);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        track(event.getPlayer());
    }

    /**
     * The entity scheduler runs on the player's own thread (main on Paper, owning region on Folia), so the location is
     * only read there, also for the first snapshot (one tick after tracking starts; until then the player has no entry).
     */
    private void track(Player player) {
        player.getScheduler().runAtFixedRate(plugin,
                task -> positions.put(player.getUniqueId(), Position.of(player.getLocation())),
                null, 1L, 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        positions.remove(event.getPlayer().getUniqueId()); // the entity task is retired with the player
    }

    /** Before ChatFormatter (HIGH), so its renderer sees the trimmed viewers. Async chat pool. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (PlainTextComponentSerializer.plainText().serialize(event.message()).startsWith(GLOBAL_PREFIX)) {
            event.message(event.message().replaceText(b -> b.matchLiteral(GLOBAL_PREFIX).once().replacement(Component.empty())));
            return; // everyone keeps receiving it
        }
        Position from = positions.get(event.getPlayer().getUniqueId());
        if (from == null) {
            return;
        }
        event.viewers().removeIf(viewer -> viewer instanceof Player player
                && !player.equals(event.getPlayer())
                && !from.near(positions.getOrDefault(player.getUniqueId(), FAR_AWAY)));
    }
}
```

Notes:

- `player.getLocation()` is never called on the chat pool; the snapshot is at most 10 ticks old, which is fine for a chat radius
- Removing the `!` changes the plain text, so this line gets the client's "modified" indicator (the global-chat rendering already does)
- A player alone in range sees only their own message; send them a hint (`event.viewers().size() <= 2`, the sender and the console) if that should not be silent
