# Paper Proxy Messaging — Examples

## Example 1: Server selector with live player counts

**Input:**
```
a compass menu in the lobby with one item per game server showing how many players are on it; clicking sends you there
```

**Output — ask the proxy, update the menu on the main thread:**

```java
import com.example.proxy.ProxyMessenger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.concurrent.CompletableFuture;

final class ServerSelector {

    private static final List<String> SERVERS = List.of("survival", "skyblock", "bedwars");

    private final ProxyMessenger messenger;

    ServerSelector(ProxyMessenger messenger) {
        this.messenger = messenger;
    }

    /** Fills the inventory once every count has answered (or timed out). */
    void refresh(Inventory menu) {
        List<CompletableFuture<Integer>> counts = SERVERS.stream()
                .map(server -> messenger.playerCount(server).exceptionally(error -> -1))
                .toList();
        CompletableFuture.allOf(counts.toArray(CompletableFuture[]::new)).whenCompleteAsync((ignored, error) -> {
            for (int i = 0; i < SERVERS.size(); i++) {
                int count = counts.get(i).join();
                ItemStack item = new ItemStack(Material.COMPASS);
                item.editMeta(meta -> meta.lore(List.of(count < 0
                        ? Component.text("unavailable", NamedTextColor.RED)
                        : Component.text(count + " playing", NamedTextColor.GRAY))));
                menu.setItem(i, item);
            }
        }, messenger.sync());
    }

    void onClick(Player player, int slot) {
        if (slot >= 0 && slot < SERVERS.size()) {
            player.closeInventory();
            messenger.connect(player, SERVERS.get(slot));
        }
    }
}
```

Notes:

- The menu opens through a player, so a carrier always exists here
- Cache the counts for a few seconds when many players open the menu at once; each open otherwise sends three requests

## Example 2: Rank purchase message with replay protection

**Input:**
```
when someone buys a rank on the shop server, every other server should show a firework message; players must not be able to fake it, and a captured message must not work twice
```

**Output — the template already signs every forward (HMAC + timestamp, 30 s window); add a random id to close the window:**

```java
import com.example.proxy.ProxyMessenger;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** payload = 16-byte random id || UTF-8 text. The signature comes from ProxyMessenger; the id stops replays. */
final class RankBroadcast {

    private static final String SUBCHANNEL = "example:rank";
    private static final long REMEMBER_MILLIS = 60_000; // longer than the 30 s signature window

    private final ProxyMessenger messenger;
    private final Map<UUID, Long> seen = new ConcurrentHashMap<>();

    /** Requires a messenger with a valid forward secret (messenger.forwardEnabled()). */
    RankBroadcast(ProxyMessenger messenger, Consumer<String> onMessage) {
        this.messenger = messenger;
        messenger.onForward(SUBCHANNEL, payload -> {
            if (payload.length <= 16) {
                return;
            }
            ByteBuffer buffer = ByteBuffer.wrap(payload);
            UUID id = new UUID(buffer.getLong(), buffer.getLong());
            long now = System.currentTimeMillis();
            seen.values().removeIf(time -> now - time > REMEMBER_MILLIS);
            if (seen.putIfAbsent(id, now) == null) {
                onMessage.accept(new String(payload, 16, payload.length - 16, StandardCharsets.UTF_8));
            }
        });
    }

    boolean send(String text) {
        UUID id = UUID.randomUUID();
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        byte[] payload = ByteBuffer.allocate(16 + body.length)
                .putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put(body).array();
        return messenger.forward("ALL", SUBCHANNEL, payload);
    }
}
```

Notes:

- The secret lives in `config.yml` on every backend; a client that does not know it cannot produce a message that passes `ForwardSigner.verify`
- The handler runs on the packet thread: hand the text to `messenger.sync()` before touching the world
- Purchases must still be stored durably (database): servers without players at that moment never receive the forward
