# Paper Custom Advancements — Examples

## Example 1: Tutorial steps awarded by plugin events

**Input:**
```
a "Tutorial" tab: set a home, visit the shop, earn 1000 coins; each step is awarded by our own plugins, the last one gives 100 XP
```

**Output — JSON per step with an impossible criterion; Java awards them from the plugins' events:**

`data/example/advancement/tutorial/earn_coins.json` (same shape for `set_home` and `visit_shop`, each with its parent):

```json
{
  "parent": "example:tutorial/visit_shop",
  "criteria": {
    "done": { "trigger": "minecraft:impossible" }
  },
  "display": {
    "icon": { "id": "minecraft:gold_ingot" },
    "title": { "text": "Getting Rich" },
    "description": { "text": "Have 1000 coins" },
    "frame": "goal"
  },
  "rewards": { "experience": 100 }
}
```

```java
import com.example.quests.Quests;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;

/** Called by the homes, shop and economy plugins (or their events) on the player's thread. */
final class TutorialSteps {

    static final NamespacedKey SET_HOME = Quests.key("tutorial/set_home");
    static final NamespacedKey VISIT_SHOP = Quests.key("tutorial/visit_shop");
    static final NamespacedKey EARN_COINS = Quests.key("tutorial/earn_coins");
    private static final long COIN_GOAL = 1000;

    private TutorialSteps() {
    }

    static void onHomeSet(Player player) {
        Quests.award(player, SET_HOME, "done");
    }

    static void onShopOpened(Player player) {
        Quests.award(player, VISIT_SHOP, "done");
    }

    /** Balance changes come from the economy plugin; award once the goal is reached. */
    static void onBalanceChanged(Player player, long balance) {
        if (balance >= COIN_GOAL) {
            Quests.award(player, EARN_COINS, "done");
        }
    }
}
```

Notes:

- Awarding a child before its parent works; the client shows the child once its parent line is visible. Keep the order natural so players are not confused
- Balance events may arrive on another thread (database callbacks): switch to the player's thread before awarding

## Example 2: /quests command and season reset

**Input:**
```
/quests shows a player's progress in chat; /quests reset <player> clears the tab for a new season (admins only)
```

**Output — read the progress, revoke all criteria for a reset:**

```java
import com.example.quests.Quests;
import com.mojang.brigadier.Command;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

final class QuestCommands {

    private QuestCommands() {
    }

    static void register(JavaPlugin plugin) {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> event.registrar().register(
                Commands.literal("quests")
                        .executes(context -> {
                            if (context.getSource().getExecutor() instanceof Player player) {
                                show(player);
                            }
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("reset")
                                .requires(source -> source.getSender().hasPermission("quests.reset"))
                                .then(Commands.argument("target", ArgumentTypes.player()).executes(context -> {
                                    Player target = context.getArgument("target", PlayerSelectorArgumentResolver.class)
                                            .resolve(context.getSource()).getFirst();
                                    // the root stays granted (tick criterion), so the tab remains visible
                                    Quests.ALL.stream().filter(key -> !key.equals(Quests.ROOT))
                                            .forEach(key -> Quests.reset(target, key));
                                    context.getSource().getSender().sendMessage(Component.text("Quests reset for " + target.getName()));
                                    return Command.SINGLE_SUCCESS;
                                })))
                        .build(), "Show or reset quest progress"));
    }

    private static void show(Player player) {
        for (var key : Quests.ALL) {
            Quests.find(key).filter(a -> a.getDisplay() != null && !key.equals(Quests.ROOT)).ifPresent(advancement -> {
                AdvancementProgress progress = player.getAdvancementProgress(advancement);
                int done = progress.getAwardedCriteria().size();
                int total = advancement.getCriteria().size();
                boolean secret = advancement.getDisplay().isHidden() && !progress.isDone();
                player.sendMessage(Component.text()
                        .append(secret ? Component.text("???") : advancement.displayName())
                        .append(Component.text(" " + done + "/" + total,
                                progress.isDone() ? NamedTextColor.GREEN : NamedTextColor.GRAY)));
            });
        }
    }
}
```

Notes:

- Resetting does not take back rewards (experience) that were already given
- The kill counter of the template lives in the player's PDC; reset it too (`data.remove(killsKey)`), or the next kill awards the old count again
