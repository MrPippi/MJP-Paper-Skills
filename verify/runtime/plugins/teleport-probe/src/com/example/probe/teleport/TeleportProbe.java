package com.example.probe.teleport;

import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import com.example.teleport.HomeTeleporter;
import com.example.teleport.SafeSpotFinder;
import com.example.teleport.SafeSpotPool;
import com.example.teleport.SafeTeleportService;
import com.example.teleport.TeleportCooldowns;
import com.example.teleport.TeleportGuard;
import com.example.teleport.TeleportSettings;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/** paper-safe-teleport: one search per request, and the request slot is freed again whether it succeeds or not. */
public final class TeleportProbe extends Probe {

    private static final int REQUESTS = 5;

    private World world;
    private TestClient client;

    @Override
    protected void start() {
        world = getServer().getWorlds().get(0);
        client = TestClient.join(world.getSpawnLocation(), "RtpTester");
        later(20L, this::spam);
    }

    private SafeTeleportService service(TeleportGuard guard, Duration cooldown) {
        TeleportSettings settings = new TeleportSettings(0, cooldown, 64, 256, 10, 0.5);
        SafeSpotFinder finder = new SafeSpotFinder(new Random(7));
        return new SafeTeleportService(this, settings, guard, new TeleportCooldowns(Clock.systemUTC(), Map.of()),
                finder, SafeSpotPool.disabled(this, finder, settings));
    }

    private void spam() {
        SafeTeleportService service = service(TeleportGuard.allowAll(), Duration.ofMinutes(1));
        client.clear();
        for (int i = 0; i < REQUESTS; i++) {
            service.requestRandom(client.player(), world);
        }
        later(200L, () -> {
            log("searches " + client.messages("Searching") + ", teleports " + client.messages("Teleported!"));
            check("repeated /rtp during the search starts one search", client.messages("Searching") == 1);
            check("repeated /rtp during the search teleports once", client.messages("Teleported!") == 1);
            service.requestRandom(client.player(), world);
            check("cooldown applies after the teleport", client.messages("Please wait") == 1);
            refused();
        });
    }

    /** The guard denies the first request only after it was accepted; the next request must not be locked out. */
    private void refused() {
        AtomicInteger calls = new AtomicInteger();
        SafeTeleportService service = service(
                p -> calls.incrementAndGet() == 2 ? Optional.of("<red>denied by probe") : Optional.empty(), Duration.ZERO);
        client.clear();
        service.requestRandom(client.player(), world);
        check("a guard can still refuse after the request was accepted", client.messages("denied by probe") == 1);
        service.requestRandom(client.player(), world);
        later(200L, () -> {
            check("a refused request does not block the next one", client.messages("Teleported!") == 1);
            home();
        });
    }

    /** A home in a two-block-high room inside solid rock, with open sky above the rock. */
    private void home() {
        Location home = world.getSpawnLocation().toBlockLocation().add(8.5, 10, 8.5);
        int y = home.getBlockY();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -1; dy <= 4; dy++) {
                    boolean room = dx == 0 && dz == 0 && (dy == 0 || dy == 1);
                    home.clone().add(dx, dy, dz).getBlock().setType(room ? Material.AIR : Material.STONE);
                }
            }
        }
        HomeTeleporter homes = new HomeTeleporter(this, TeleportGuard.allowAll());
        homes.teleportHome(client.player(), home);
        later(40L, () -> {
            log("home at y " + y + ", player at y " + client.player().getLocation().getY() + ", messages "
                    + client.received(ClientboundSystemChatPacket.class).stream().map(p -> p.content().getString()).toList());
            check("a home below the surface keeps its height", client.player().getLocation().getBlockY() == y);
            home.getBlock().setType(Material.LAVA);
            homes.teleportHome(client.player(), home);
            later(40L, () -> {
                check("an unsafe home moves to a safe spot nearby", client.player().getLocation().getBlockY() == y + 5);
                client.quit();
                poolTickets();
            });
        });
    }

    /** close() releases the pool's own chunk tickets and keeps a ticket the plugin holds for something else. */
    private void poolTickets() {
        TeleportSettings settings = new TeleportSettings(0, Duration.ZERO, 64, 256, 10, 0.5);
        SafeSpotPool pool = new SafeSpotPool(this, new SafeSpotFinder(new Random(11)), world.getUID(), settings, 1);
        world.addPluginChunkTicket(0, 0, this);
        pool.start();
        later(200L, () -> {
            int held = tickets();
            pool.close();
            log("tickets with a filled pool " + held + ", after close " + tickets());
            check("the pool holds a ticket for its spot", held == 2);
            check("close() keeps the plugin's other ticket", tickets() == 1 && world.getPluginChunkTickets(0, 0).contains(this));
            finish();
        });
    }

    private int tickets() {
        return world.getPluginChunkTickets().getOrDefault(this, java.util.List.of()).size();
    }
}
