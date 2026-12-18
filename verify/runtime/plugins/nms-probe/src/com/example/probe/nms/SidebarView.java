package com.example.probe.nms;

import com.example.probe.client.TestClient;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.world.scores.DisplaySlot;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Replays the scoreboard packets a client received: what its sidebar shows, and packets a real client would reject. */
final class SidebarView {

    private record Line(String text, int score) {
    }

    private final Map<String, Map<String, Line>> objectives = new HashMap<>();
    private String sidebar = "";
    private int duplicateObjectives;

    static SidebarView of(TestClient client) {
        SidebarView view = new SidebarView();
        for (Packet<?> packet : client.received(Packet.class)) {
            view.apply(packet);
        }
        return view;
    }

    private void apply(Packet<?> packet) {
        if (packet instanceof ClientboundSetObjectivePacket p) {
            if (p.getMethod() == ClientboundSetObjectivePacket.METHOD_ADD) {
                if (objectives.putIfAbsent(p.getObjectiveName(), new HashMap<>()) != null) {
                    duplicateObjectives++;
                }
            } else if (p.getMethod() == ClientboundSetObjectivePacket.METHOD_REMOVE) {
                objectives.remove(p.getObjectiveName());
            }
        } else if (packet instanceof ClientboundSetDisplayObjectivePacket p && p.getSlot() == DisplaySlot.SIDEBAR) {
            sidebar = p.getObjectiveName();
        } else if (packet instanceof ClientboundSetScorePacket p && objectives.containsKey(p.objectiveName())) {
            objectives.get(p.objectiveName()).put(p.owner(),
                    new Line(p.display().map(c -> c.getString()).orElse(p.owner()), p.score()));
        } else if (packet instanceof ClientboundResetScorePacket p && objectives.containsKey(p.objectiveName())) {
            objectives.get(p.objectiveName()).remove(p.owner());
        }
    }

    /** Visible lines from top to bottom; empty when no sidebar is shown. */
    List<String> lines() {
        return objectives.getOrDefault(sidebar, Map.of()).values().stream()
                .sorted(Comparator.comparingInt(Line::score).reversed()).map(Line::text).toList();
    }

    /** A vanilla client throws when an objective name is added twice. */
    boolean valid() {
        return duplicateObjectives == 0;
    }
}
