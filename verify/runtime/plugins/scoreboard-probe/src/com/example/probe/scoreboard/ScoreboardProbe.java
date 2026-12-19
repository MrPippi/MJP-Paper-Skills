package com.example.probe.scoreboard;

import com.example.board.Boards;
import com.example.board.PlayerBoard;
import com.example.board.Rank;
import com.example.board.health.HealthBelowName;
import com.example.board.match.MatchBoard;
import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** paper-scoreboard (template and example classes in this jar): two simulated players, scoreboard packets counted per viewer. */
public final class ScoreboardProbe extends Probe {

    private static final Component TITLE = Component.text("Title");

    private final Map<String, Rank> ranks = new HashMap<>(Map.of(
            "Alice", new Rank("admin", 100, Component.text("[Admin] "), NamedTextColor.RED),
            "Bob", new Rank("member", 0, Component.empty(), NamedTextColor.GRAY)));

    private Boards boards;
    private TestClient alice;
    private TestClient bob;

    @Override
    protected void start() {
        boards = new Boards(player -> ranks.get(player.getName()));
        getServer().getPluginManager().registerEvents(boards, this);
        alice = TestClient.join(getServer().getWorlds().get(0).getSpawnLocation(), "Alice");
        bob = TestClient.join(getServer().getWorlds().get(0).getSpawnLocation(), "Bob");
        later(5L, () -> {
            sidebar();
            nameTags();
            later(5L, this::damageAndTakeover);
        });
    }

    private void sidebar() {
        PlayerBoard board = boards.of(alice.player()).orElseThrow();
        check("every player has their own scoreboard", board.isShown()
                && alice.player().getScoreboard() != bob.player().getScoreboard());
        clear();
        board.update(TITLE, text("a", "same", "same", "d"));
        check("first update: one objective, one display slot, 4 named lines", alice.received(ClientboundSetObjectivePacket.class).size() == 1
                && alice.received(ClientboundSetDisplayObjectivePacket.class).size() == 1
                && visible(alice, "a") == 1 && visible(alice, "same") == 2 && visible(alice, "d") == 1);
        Objective sidebar = alice.player().getScoreboard().getObjective(DisplaySlot.SIDEBAR);
        check("equal lines stay separate, top line has the highest score", sidebar != null
                && alice.player().getScoreboard().getEntries().stream().filter(e -> e.startsWith("line_")).count() == 4
                && sidebar.getScore("line_0").getScore() > sidebar.getScore("line_3").getScore());
        check("the other player received nothing", scoreboardPackets(bob) == 0);

        clear();
        board.update(TITLE, text("a", "same", "same", "d"));
        check("unchanged update sends nothing", scoreboardPackets(alice) == 0);

        clear();
        board.update(TITLE, text("a", "same", "changed", "d"));
        check("one changed line is one score packet", scoreboardPackets(alice) == 1 && visible(alice, "changed") == 1);

        clear();
        board.update(TITLE, text("a", "same"));
        check("two fewer lines are two resets", scoreboardPackets(alice) == 2 && alice.received(ClientboundResetScorePacket.class).size() == 2);

        clear();
        List<Component> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(Component.text("row " + i));
        }
        board.update(TITLE, many);
        check("20 lines are cut to 15", alice.player().getScoreboard().getEntries().stream().filter(e -> e.startsWith("line_")).count() == 15);

        clear();
        sidebar.numberFormat(NumberFormat.blank());
        sidebar.displayName(TITLE);
        check("numberFormat and displayName send a packet even when unchanged", alice.received(ClientboundSetObjectivePacket.class).size() == 2);

        board.update(TITLE, List.of());
        check("an empty update hides the sidebar", alice.player().getScoreboard().getObjective(DisplaySlot.SIDEBAR) == null);
        board.update(TITLE, text("back"));
        check("the sidebar can come back", alice.player().getScoreboard().getObjective(DisplaySlot.SIDEBAR) != null);
    }

    private void nameTags() {
        Team onBob = bob.player().getScoreboard().getEntryTeam("Alice");
        Team onAlice = alice.player().getScoreboard().getEntryTeam("Alice");
        check("Alice's rank is on Alice's and on Bob's board", onBob != null && onAlice != null && onBob.getName().equals("admin")
                && onBob.prefix().equals(Component.text("[Admin] ")) && onBob.color().equals(NamedTextColor.RED));
        check("tab list order follows the rank", alice.player().getPlayerListOrder() == 100 && bob.player().getPlayerListOrder() == 0);
        clear();
        boards.refreshRank(alice.player());
        check("refreshing an unchanged rank sends no team packet", bob.received(ClientboundSetPlayerTeamPacket.class).isEmpty());
        ranks.put("Alice", ranks.get("Bob"));
        boards.refreshRank(alice.player());
        check("a rank change moves the name to the other team on every board",
                "member".equals(bob.player().getScoreboard().getEntryTeam("Alice").getName())
                        && "member".equals(alice.player().getScoreboard().getEntryTeam("Alice").getName())
                        && !bob.player().getScoreboard().getTeam("admin").hasEntry("Alice"));
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        check("nothing was written to the main scoreboard", main.getTeams().isEmpty() && main.getObjectives().isEmpty());
    }

    private void damageAndTakeover() {
        health();
        friendlyFire();
        match();

        PlayerBoard board = boards.of(alice.player()).orElseThrow();
        Scoreboard foreign = Bukkit.getScoreboardManager().getNewScoreboard();
        alice.player().setScoreboard(foreign);
        clear();
        board.update(TITLE, text("fight"));
        check("another plugin's scoreboard is left alone", !board.isShown() && alice.player().getScoreboard() == foreign && scoreboardPackets(alice) == 0);

        bob.quit();
        later(5L, () -> {
            check("a player who quit leaves every board", board.scoreboard().getEntryTeam("Bob") == null && boards.of(bob.player()).isEmpty());
            CompletableFuture.supplyAsync(() -> {
                try {
                    Bukkit.getScoreboardManager().getNewScoreboard();
                    return "no exception";
                } catch (IllegalStateException e) {
                    return String.valueOf(e.getMessage());
                }
            }).thenAccept(message -> later(1L, () -> {
                log("getNewScoreboard() off the main thread -> " + message);
                check("creating a scoreboard off the main thread throws", message.startsWith("Asynchronous scoreboard creation"));
                boards.releaseAll();
                check("release does not replace the other plugin's scoreboard", alice.player().getScoreboard() == foreign);
                boards.add(alice.player());
                boards.releaseAll();
                check("release returns to the main scoreboard",
                        alice.player().getScoreboard() == Bukkit.getScoreboardManager().getMainScoreboard());
                finish();
            }));
        });
    }

    private void health() {
        Scoreboard scratch = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective vanilla = scratch.registerNewObjective("hp", Criteria.HEALTH, Component.text("hp"));
        boolean empty = !vanilla.getScore("Alice").isScoreSet();
        String error = "no exception";
        try {
            vanilla.getScore("Alice").setScore(5);
        } catch (IllegalStateException e) {
            error = e.getMessage();
        }
        log("Criteria.HEALTH: empty " + empty + ", setScore -> " + error);
        check("Criteria.HEALTH starts empty and is read-only", empty && "Cannot modify read-only score".equals(error));
        new HealthBelowName(boards).refresh();
        Objective below = bob.player().getScoreboard().getObjective(DisplaySlot.BELOW_NAME);
        check("health below the name is filled for every viewer", below != null && below.getScore("Alice").getScore() == 20);
    }

    private void friendlyFire() {
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        Team vanilla = main.registerNewTeam("peace");
        vanilla.setAllowFriendlyFire(false);
        vanilla.addEntry("Alice");
        vanilla.addEntry("Bob");
        Scoreboard personal = alice.player().getScoreboard();
        alice.player().setScoreboard(main);                          // only the attacker changes: Bob keeps his own board
        boolean onMain = hit(alice.player(), bob.player());
        alice.player().setScoreboard(personal);
        boolean onPersonal = hit(alice.player(), bob.player());
        vanilla.unregister();
        log("vanilla team without friendly fire: damage on main board " + onMain + ", with a personal board " + onPersonal);
        check("a vanilla team prevents damage only while the attacker uses the main scoreboard", !onMain && onPersonal);
    }

    private void match() {
        MatchBoard match = new MatchBoard();
        Scoreboard lobby = bob.player().getScoreboard();
        match.join(alice.player(), MatchBoard.Side.RED);
        match.join(bob.player(), MatchBoard.Side.RED);
        boolean teamMates = hit(alice.player(), bob.player());
        check("match: team mates cannot hurt each other", !teamMates);
        clear();
        match.update(59, 1, 0);
        check("match: one change reaches every viewer once", visible(alice, "Time  0:59") == 1 && visible(bob, "Time  0:59") == 1
                && alice.received(ClientboundSetScorePacket.class).size() == 2);
        match.leave(alice.player());
        match.leave(bob.player());
        check("match: leaving restores the previous scoreboard", bob.player().getScoreboard() == lobby
                && boards.of(alice.player()).orElseThrow().isShown());
    }

    private boolean hit(Player attacker, Player victim) {
        victim.setNoDamageTicks(0);
        victim.setHealth(20);
        victim.damage(4, attacker);
        return victim.getHealth() < 20;
    }

    private void clear() {
        alice.clear();
        bob.clear();
    }

    private static long scoreboardPackets(TestClient client) {
        return client.received(Packet.class).stream().filter(p -> p instanceof ClientboundSetScorePacket || p instanceof ClientboundResetScorePacket
                || p instanceof ClientboundSetObjectivePacket || p instanceof ClientboundSetDisplayObjectivePacket
                || p instanceof ClientboundSetPlayerTeamPacket).count();
    }

    private static long visible(TestClient client, String text) {
        return client.received(ClientboundSetScorePacket.class).stream()
                .filter(p -> p.display().isPresent() && p.display().get().getString().equals(text)).map(ClientboundSetScorePacket::owner).distinct().count();
    }

    private static List<Component> text(String... lines) {
        List<Component> result = new ArrayList<>();
        for (String line : lines) {
            result.add(Component.text(line));
        }
        return result;
    }
}
