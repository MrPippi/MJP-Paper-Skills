# Results

Runs of 2026-12-22 with Claude Code 2.1.355 and registry 7.12.0. How the tasks work: [`README.md`](README.md).

**On the first nine tasks the skills clearly helped the smaller model and did not measurably help the larger one.** On a
tenth, taken from bugs in a real project, they decided the result for the larger models too: see
[A task from a real project](#a-task-from-a-real-project).

| Model | Tasks | With skills | Without skills |
|---|---|---|---|
| Claude Haiku 5.5 | first six, 3 runs each | **14/18** | 7/18 |
| Claude Sonnet 5.6 | first six, 1 run each | 6/6 | 6/6 |
| Claude Sonnet 5.6 | three complex ones, 3 runs each | 8/9 | 9/9 |

## By task

| Task | Haiku, with | Haiku, without | Sonnet, with | Sonnet, without |
|---|---|---|---|---|
| `recipes` | 2/3 | 0/3 | 1/1 | 1/1 |
| `enchantment` | 2/3 | 0/3 | 1/1 | 1/1 |
| `food-item` | 2/3 | 1/3 | 1/1 | 1/1 |
| `arena-world` | 2/3 | 0/3 | 1/1 | 1/1 |
| `folia` | 3/3 | 3/3 | 1/1 | 1/1 |
| `nms-actionbar` | 3/3 | 3/3 | 1/1 | 1/1 |
| `economy` | – | – | 3/3 | 3/3 |
| `item-vault` | – | – | 3/3 | 3/3 |
| `nms-guard` | – | – | 2/3 | 3/3 |

- Without the skills, 6 of Haiku's 11 failures did not compile (API that does not exist) and 5 failed on the
  server: recipes gone after `/minecraft:reload`, world data left on disk.
- Haiku opened the matching skill in 13 of 18 runs. The other 5 were `folia` and `nms-actionbar`, which it
  also solved without skills. Sonnet always used the matching skill.
- The skills cost more: the average Sonnet run was about twice as expensive with them, the average Haiku run
  about 1.7 times.

## A task from a real project

Runs of 2026-12-24 with the skills of registry 7.13.0. The first nine tasks were made up. This one, `kit-editor`, comes from the
history of a real plugin project, where items were lost again and again while players edited a kit in their own inventory. The skill
`paper-temporary-inventory` was written after the runs without skills, and the bar for keeping it, 5 of 6 passed runs, was set before the
runs with it.

| Request | Skills | Claude Opus 5.6 | Claude Sonnet 5.6 |
|---|---|---|---|
| The feature in everyday words (the task as it is now) | none | 0/3 | 0/3 |
| The same, with all skills installed | yes | **3/3** | **3/3** |
| The same plus one sentence: items must never be lost or duplicated, whatever happens | none | 3/3 | 3/3 |

- **One bug decided it.** All six failing plugins kept the player's real items in a file of their own and deleted it when editing ended. If
  the server saves the player during editing and is killed soon after, the player file still holds the kit and the real items are gone. They
  passed 14 or 15 of the 16 checks; one of them also let kit items out through the cursor and the crafting grid.
- **The models can do it, they just need the hint.** One sentence in the request had the same effect as the skill. A skill is worth it
  when nobody thinks of that sentence.
- The agents found the skill by themselves in all six runs. Cost per run rose from $0.61 to $0.65 (Opus) and from $0.14 to $0.23 (Sonnet).
- **Limits.** Three runs per cell, one task, and the author of the skill also wrote the checks. The crash has to hit a short moment, so the
  bug is rare; it costs a player the whole inventory when it does.

## Where the skills fell short

Five runs failed although the agent had read the matching skill. All five skills were corrected afterwards
(registry 7.12.1); the results above are from before that and have not been repeated:

| Skill | What the code got wrong |
|---|---|
| `paper-custom-recipes` | Used `CraftingBookCategory.FOOD`, which does not exist (`MISC`) |
| `paper-data-components` | Treated the read-only `PersistentDataContainerView` of an `ItemStack` as a `PersistentDataContainer` |
| `paper-registry-events` | Guessed a tag for "swords only" instead of `ItemTypeTagKeys.SWORDS` |
| `paper-disposable-world` | Appended `dimensions/minecraft` to the main world's `getWorldPath()`, which is already inside it |
| `nms-custom-entity` | The mob burned in daylight; the skill does not cover it |

## Limits

- **Small sample.** Haiku's difference is only just statistically significant (Fisher's exact test, p ≈ 0.04),
  and runs of the same task are not independent.
- **Not a neutral choice of tasks.** The author of the skills chose them, where the skills should help.
- **The agent could not compile or run anything.** In a normal project it can fix compile errors itself, so
  the difference for smaller models may be smaller there.
- **Ceiling.** Sonnet passed almost everything, so these tasks cannot show a small benefit. Vague requests, and
  Minecraft versions newer than the model, were not tested.
- **One correction.** The `nms-guard` probe first placed a villager in the guard's path and failed all six
  runs. The table shows the same generated code graded again with the fixed probe.
- Only Claude models were tested.
