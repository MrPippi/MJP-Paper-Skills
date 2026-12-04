# Paper Custom Advancements

## Purpose

Custom advancements give quests, achievements and tutorials the vanilla UI: their own tab and background, toasts, chat announcements and progress bars, without a GUI plugin. The reliable way is a data pack bundled in the plugin (see `paper-datapack-bundling`) whose advancements use **condition-free triggers**, while the plugin decides when a criterion is met:

| Choice | Why |
|------|------|
| Data pack, not `Bukkit.getUnsafe().loadAdvancement` | The unsafe call is deprecated, bypasses the data pack system and is lost on `/minecraft:reload` |
| `minecraft:impossible` criteria + `awardCriteria` from Java | Game logic stays in the plugin; the JSON has no conditions to break between versions |
| `minecraft:tick` for the root | Granted to every player on the first tick, so the tab shows at once |
| One criterion per step (`kill_1`..`kill_5`) | The client shows "3/5" when every criterion is required |

Version check (vanilla advancement JSON of 1.21.11 and 26.3 compared file by file): `display`, `parent`, `requirements` and `rewards.experience` are written the same way; trigger **conditions** changed (entity conditions went from a list with `"condition"` to one object with `"type": "minecraft:entity_properties"`). Condition-free advancements work on both.

---

## Platform Requirements

- Paper 1.21.11 / 26.3: `Advancement`, `AdvancementProgress`, `AdvancementDisplay`, `PlayerAdvancementDoneEvent`, `DATAPACK_DISCOVERY` have identical signatures; compile-verified on both
- Runtime-checked (26.3 and 1.21.11, no player): the four advancements load from the bundled pack with the right tab, parents, criteria, requirements, frames and hidden flag, and survive `/minecraft:reload`; awarding needs a player and is not tested automatically

---

## Generated Code

### slayer.json (progress bar)

```json
{
  "parent": "example:quests/first_steps",
  "criteria": {
    "kill_1": { "trigger": "minecraft:impossible" },
    "kill_5": { "trigger": "minecraft:impossible" }
  },
  "requirements": [["kill_1"], ["kill_2"], ["kill_3"], ["kill_4"], ["kill_5"]],
  "display": { "icon": { "id": "minecraft:iron_sword" }, "title": { "text": "Slayer" }, "frame": "goal" },
  "rewards": { "experience": 50 }
}
```

(`kill_2` to `kill_4` omitted here; the full file is in SKILL.md)

### Quests.java (awarded from Java)

```java
public static void progress(Player player, NamespacedKey key, String prefix, int count) {
    find(key).ifPresent(advancement -> {
        AdvancementProgress progress = player.getAdvancementProgress(advancement);
        for (int i = 1; i <= count; i++) {
            progress.awardCriteria(prefix + i);    // false when already awarded, harmless
        }
    });
}
```

---

## Rules

- Put advancements in the plugin's bundled data pack, under `data/<namespace>/advancement/` (singular since 1.21)
- Use only `minecraft:impossible` / `minecraft:tick` and decide in the plugin; for vanilla conditions ship per-version folders
- Give the root a `minecraft:tick` criterion so the tab appears
- Progress bars: one requirement list per criterion; several criteria in one list mean "any one"
- Call `awardCriteria` on the player's thread (the main thread on Paper); keep counters in the player's PDC so restarts keep them
- Rewrite announcements with `PlayerAdvancementDoneEvent#message(...)`; `null` hides them
- Reset with `revokeCriteria`; rewards already given are not taken back
- `rewards.loot` changed type in 26.3; `experience` is the portable reward
