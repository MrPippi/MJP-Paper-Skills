# Paper Resource Pack — Examples

## Example 1: Self-hosted pack from the plugin folder

**Input:**
```
we have no CDN; serve plugins/MyPack/pack.zip from the server itself on port 8765 and send it to everyone
```

**Output — the JDK HttpServer serves the zip, the hash comes from the same bytes:**

```java
import com.example.resourcepack.PackDelivery;
import com.example.resourcepack.PackHasher;
import com.example.resourcepack.PackSpec;
import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.text.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serves one zip over HTTP. Players download it from the server's public address, so the port must be open. */
final class PackHost implements AutoCloseable {

    private final HttpServer server;
    private final ExecutorService executor;

    private PackHost(HttpServer server, ExecutorService executor) {
        this.server = server;
        this.executor = executor;
    }

    /** Blocking (reads and hashes the zip): call from onEnable before players can join, or off the main thread. */
    static PackHost start(Path zip, String publicHost, int port, PackDelivery delivery) throws IOException {
        byte[] bytes = Files.readAllBytes(zip);               // served from memory: the hash always matches
        String sha1 = PackHasher.sha1(zip);
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/pack.zip", exchange -> {
            try (exchange) {
                if (!"GET".equals(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type", "application/zip");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
        });
        ExecutorService executor = Executors.newFixedThreadPool(4);
        server.setExecutor(executor); // HttpServer#stop does not shut a user-supplied executor down
        server.start();
        // The hash in the query string makes the URL change with the content, so no cache serves an old zip.
        URI uri = URI.create("http://" + publicHost + ":" + port + "/pack.zip?h=" + sha1);
        delivery.setPacks(List.of(PackSpec.named("main", uri, sha1, true, Component.text("Custom items need this pack"))));
        return new PackHost(server, executor);
    }

    @Override
    public void close() {
        server.stop(0); // in onDisable, so a reload can bind the port again
        executor.shutdownNow(); // otherwise the pool threads outlive the plugin
    }
}
```

Notes:

- `publicHost` is the address players connect to (`play.example.com`), not `0.0.0.0` or `127.0.0.1`
- Binding to all interfaces is required here (players download it), unlike the 127.0.0.1-only API in `paper-embedded-http`; serve nothing but the zip
- After replacing `pack.zip`, restart the host (or rebuild it in `/packreload`) so bytes and hash change together

## Example 2: Minigame pack only while in the arena

**Input:**
```
players in the paintball arena get an extra pack with paint textures; it is removed when they leave the arena
```

**Output — add on top of the main pack, remove by id:**

```java
import com.example.resourcepack.PackSpec;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.resource.ResourcePackStatus;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.net.URI;

final class ArenaPack {

    private final PackSpec pack = PackSpec.named("paintball",
            URI.create("https://cdn.example.com/paintball-3.zip"),
            "0123456789abcdef0123456789abcdef01234567", false,
            Component.text("Paint textures for this arena"));

    /** addingRequest keeps every pack the player already has (replace = false). */
    void onArenaJoin(Player player) {
        player.sendResourcePacks(ResourcePackRequest.addingRequest(pack.info())
                .callback((id, status, audience) -> {
                    if (status == ResourcePackStatus.DECLINED || status == ResourcePackStatus.FAILED_DOWNLOAD) {
                        audience.sendMessage(Component.text("Without the arena pack, paint shows as wool.", NamedTextColor.GRAY));
                    }
                }));
    }

    void onArenaLeave(Player player) {
        player.removeResourcePacks(pack.id());
    }
}
```

Notes:

- Adding or removing a pack makes the client reload its resources (a short loading screen); do it at arena join / leave, not mid-round
- Packs stack in the order they were added, so the arena pack overrides the main pack while it is loaded
- `removeResourcePacks(id)` only affects that pack; `clearResourcePacks()` would also remove the main pack
