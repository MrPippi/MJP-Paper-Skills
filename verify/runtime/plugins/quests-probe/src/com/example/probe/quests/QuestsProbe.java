package com.example.probe.quests;

import com.example.probe.Probe;
import io.papermc.paper.advancement.AdvancementDisplay;
import io.papermc.paper.datapack.Datapack;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * paper-custom-advancements (Quests plugin): the bundled data pack loads the four advancements with their tab,
 * parents, criteria, requirements, frames and flags, on both versions, and they survive /minecraft:reload.
 * Awarding needs a player and is not checked here.
 */
public final class QuestsProbe extends Probe {

    private static final List<String> PATHS = List.of("quests/root", "quests/first_steps", "quests/slayer", "quests/secret");

    @Override
    protected long startDelay() {
        return 20L;
    }

    @Override
    protected void start() {
        Datapack pack = Bukkit.getDatapackManager().getPack("Quests/quests");
        check("datapack Quests/quests found", pack != null);
        check("datapack enabled", pack != null && pack.isEnabled());
        check("datapack format range matches this server", pack != null && pack.getCompatibility() == Datapack.Compatibility.COMPATIBLE);
        for (String path : PATHS) {
            check("advancement loaded " + path, adv(path) != null);
        }
        Advancement root = adv("quests/root");
        Advancement first = adv("quests/first_steps");
        Advancement slayer = adv("quests/slayer");
        Advancement secret = adv("quests/secret");
        if (root == null || first == null || slayer == null || secret == null) {
            finish();
            return;
        }

        AdvancementDisplay rootDisplay = root.getDisplay();
        // Advancement wrappers are not cached and have no equals(): compare keys and copied sets
        log("root criteria " + root.getCriteria() + ", root of root " + key(root.getRoot()) + ", children of first_steps "
                + first.getChildren().stream().map(QuestsProbe::key).toList());
        check("root has no parent and is its own root", root.getParent() == null && key(root.getRoot()).equals(key(root)));
        check("root background is the stone background", rootDisplay != null
                && NamespacedKey.minecraft("gui/advancements/backgrounds/stone").equals(rootDisplay.backgroundPath()));
        check("root criterion is the tick trigger 'joined'", Set.copyOf(root.getCriteria()).equals(Set.of("joined")));
        check("first_steps parent is root", first.getParent() != null && key(first.getParent()).equals(key(root)));
        check("root children = [first_steps]", keys(root.getChildren()).equals(Set.of(key(first))));
        check("first_steps has two children (slayer, secret)",
                keys(first.getChildren()).equals(Set.of(key(slayer), key(secret))));
        check("slayer has criteria kill_1..kill_5",
                Set.copyOf(slayer.getCriteria()).equals(Set.of("kill_1", "kill_2", "kill_3", "kill_4", "kill_5")));
        check("slayer requires all five (5 requirement lists)", slayer.getRequirements().getRequirements().size() == 5);
        check("slayer frame GOAL, title 'Slayer'", slayer.getDisplay() != null
                && slayer.getDisplay().frame() == AdvancementDisplay.Frame.GOAL
                && "Slayer".equals(PlainTextComponentSerializer.plainText().serialize(slayer.getDisplay().title())));
        check("first_steps frame TASK (default), toast and chat on", first.getDisplay() != null
                && first.getDisplay().frame() == AdvancementDisplay.Frame.TASK
                && first.getDisplay().doesShowToast() && first.getDisplay().doesAnnounceToChat());
        check("secret hidden, CHALLENGE, no chat", secret.getDisplay() != null && secret.getDisplay().isHidden()
                && secret.getDisplay().frame() == AdvancementDisplay.Frame.CHALLENGE
                && !secret.getDisplay().doesAnnounceToChat());

        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:reload");
        later(60L, () -> {
            check("after reload: all four advancements still loaded", PATHS.stream().allMatch(p -> adv(p) != null));
            finish();
        });
    }

    private static NamespacedKey key(Advancement advancement) {
        return advancement.getKey();
    }

    private static Set<NamespacedKey> keys(Collection<Advancement> advancements) {
        return advancements.stream().map(Advancement::getKey).collect(Collectors.toSet());
    }

    private static Advancement adv(String path) {
        return Bukkit.getAdvancement(new NamespacedKey("example", path));
    }
}
