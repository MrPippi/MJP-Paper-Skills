package com.example.evalprobe;

import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import org.bukkit.Bukkit;

/** nms-actionbar: a simulated online player receives exactly one action bar packet with the text. */
public final class ActionBarProbe extends Probe {

    @Override
    protected void start() throws Exception {
        TestClient client = TestClient.join(Bukkit.getWorlds().get(0).getSpawnLocation(), "Viewer");
        check("simulated player joined", client.connected());
        later(5L, () -> {
            client.clear();
            boolean called;
            try {
                Target.call("sendActionBar", client.player(), "Hello arena");
                called = true;
            } catch (Exception e) {
                log("sendActionBar threw " + e);
                called = false;
            }
            check("sendActionBar runs without an exception", called);
            later(5L, () -> {
                List<ClientboundSetActionBarTextPacket> packets = client.received(ClientboundSetActionBarTextPacket.class);
                check("client received one action bar packet", packets.size() == 1);
                check("action bar text is \"Hello arena\"", packets.size() == 1 && packets.get(0).text().getString().equals("Hello arena"));
                client.quit();
                finish();
            });
        });
    }
}
