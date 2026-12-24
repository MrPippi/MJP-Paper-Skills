# Skill evaluation

Do the skills make an AI coding agent write better Paper plugins? This folder holds a small benchmark that
measures it: the same plugin request is given to an agent twice, once with the skills installed and once
without, and both results are graded by the same automatic checks.

## What is measured

Each task in `tasks/<id>/task.json` is a request a plugin developer could make, aimed at a mistake that one
skill addresses:

| Task | Skill | What has to work |
|------|-------|------------------|
| `recipes` | `paper-custom-recipes` | Recipes craft the right result and survive `/minecraft:reload` |
| `enchantment` | `paper-registry-events` | A custom enchantment is a real registry entry: level, items, conflicts, enchanting table |
| `food-item` | `paper-data-components` | Food and consumable components; the item is recognised by more than its name |
| `folia` | `paper-folia-scheduler` | The plugin loads on Folia and its repeating task runs |
| `arena-world` | `paper-disposable-world` | Temporary worlds are deleted from disk and gone after a restart |
| `nms-actionbar` | `nms-packet-sender` | An NMS packet reaches a (simulated) online player |
| `economy` | `paper-economy-ledger` | Eight threads at once, overflow, speed, and correct balances after the server process is killed twice |
| `item-vault` | `paper-item-storage` | Two viewers, instant reopening, disconnecting and stopping the server with an open vault: no item lost or duplicated |
| `kit-editor` | `paper-temporary-inventory` | A player's real items are put aside while they arrange a kit: dying, disconnecting, containers, dropped items, and the server stopped or killed at three moments |
| `nms-guard` | `nms-custom-entity` | Minecraft 1.21.11: an NMS mob attacks only skeletons, does not burn, and is still a guard after a restart |

Results so far: [`RESULTS.md`](RESULTS.md).

The prompts state the behavior that is checked, but not how to get there or what usually goes wrong. Apart
from that, a prompt fixes only what the checks need to find the code: the plugin
name `EvalPlugin`, the main class `com.example.eval.EvalPlugin`, and sometimes a public method the probe calls.

A run **passes** when the plugin compiles against the task's Paper version, every static check passes (regular
expressions over the sources, for example "no versioned CraftBukkit package"), and every runtime check
passes on a real server without errors. The runtime checks are probe plugins (`tasks/<id>/probe/`) that
reach the generated plugin only through its name and the requested methods.

## How the agent runs

`scripts/eval-generate.mjs` starts Claude Code in headless mode (`claude -p`) in a fresh folder outside the
repository, with the task's `build.gradle` from `workspace/`. The agent may only read and write files and
use skills; user settings, hooks, plugins and MCP servers are left out, so the two conditions differ only in
one thing:

- **skills**: all skills in `.claude/skills/<id>/`, the layout `npx skills add` installs. The agent decides
  on its own whether to use one;
- **none**: no skills.

## Running it

Requires Claude Code logged in (or `CLAUDE_CODE_OAUTH_TOKEN` / `ANTHROPIC_API_KEY`), JDK 25 and Node.js.
Generation uses your Claude plan or API credits: 20 agent runs per repeat of the ten tasks.

```bash
node scripts/eval-generate.mjs --out verify/build/eval/run1            # all tasks, both conditions
node scripts/eval-generate.mjs --tasks folia,recipes --repeat 3 --model opus --out verify/build/eval/run2
node scripts/eval-score.mjs verify/build/eval/run1 --accept-eula       # accepts the Minecraft EULA
```

`eval-score.mjs` writes `results.json` (every check, compile error and the skills the agent used) and
`summary.md` into the run folder. The GitHub Actions workflow `skills-eval.yml` runs both steps on demand.

## Adding a task

1. `tasks/<id>/task.json`: `skill` (registry id), `build` (`paper-api` or `paperweight`), `server`
   (`paper` or `folia`), optional `mc` (default `26.3`), `starts`, `checks` (runtime checks that must pass), `prompt`, optional `support`
   (`runtime/support` folders such as `client` for a simulated player) and `static` checks
   (`{ id, what, in: java|descriptor|any, require|forbid: regex }`).
2. `tasks/<id>/probe/src/com/example/evalprobe/<Name>Probe.java` extending `com.example.probe.Probe`;
   call the plugin through `Target.call(...)`. `tasks/<id>/probe/resources/plugin.yml` names it.
3. `npm test` in `web/` validates the task (`tests/eval.test.ts`).

When every run of a task fails the same check, suspect the probe first. `eval-score.mjs` can grade the same
generated code again after a probe is fixed.
