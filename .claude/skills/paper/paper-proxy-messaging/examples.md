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

## Example 2: Signed cross-server message

**Input:**
```
when someone buys a rank on the shop server, every other server should show a firework message; players must not be able to fake it
```

**Output — HMAC with a secret shared only by the backends:**

```java
import com.example.proxy.ProxyMessenger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Consumer;

/** payload = 32-byte HMAC-SHA256 || 8-byte timestamp || UTF-8 text. Old or tampered messages are dropped. */
final class SignedBroadcast {

    private static final String SUBCHANNEL = "example:rank";
    private static final int MAC_LENGTH = 32;
    private static final long MAX_AGE_MILLIS = 30_000;

    private final ProxyMessenger messenger;
    private final SecretKeySpec key;

    /** The secret comes from the config of every backend, never from code or the proxy. */
    SignedBroadcast(ProxyMessenger messenger, byte[] secret, Consumer<String> onMessage) {
        if (secret.length < 32) {
            throw new IllegalArgumentException("Use a secret of at least 32 bytes");
        }
        this.messenger = messenger;
        this.key = new SecretKeySpec(secret.clone(), "HmacSHA256");
        messenger.onForward(SUBCHANNEL, payload -> verify(payload).ifPresent(onMessage));
    }

    boolean send(String text) {
        byte[] body = ByteBuffer.allocate(8 + text.getBytes(StandardCharsets.UTF_8).length)
                .putLong(System.currentTimeMillis()).put(text.getBytes(StandardCharsets.UTF_8)).array();
        byte[] signed = ByteBuffer.allocate(MAC_LENGTH + body.length).put(mac(body)).put(body).array();
        return messenger.forward("ALL", SUBCHANNEL, signed);
    }

    private Optional<String> verify(byte[] payload) {
        if (payload.length < MAC_LENGTH + 8) {
            return Optional.empty();
        }
        byte[] body = Arrays.copyOfRange(payload, MAC_LENGTH, payload.length);
        if (!MessageDigest.isEqual(mac(body), Arrays.copyOf(payload, MAC_LENGTH))) {
            return Optional.empty();
        }
        ByteBuffer buffer = ByteBuffer.wrap(body);
        long age = System.currentTimeMillis() - buffer.getLong();
        if (age < 0 || age > MAX_AGE_MILLIS) {
            return Optional.empty(); // replayed or clock far off
        }
        return Optional.of(new String(body, 8, body.length - 8, StandardCharsets.UTF_8));
    }

    private byte[] mac(byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
```

Notes:

- Within `MAX_AGE_MILLIS` a captured message could be replayed; add a random id and remember recent ids if that matters
- Purchases must still be stored durably (database): servers without players at that moment never receive the forward
