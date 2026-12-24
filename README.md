<div align="center">

# MJP Skills — Minecraft Java Plugin Skills

**Compile-verified Agent Skills for Minecraft Paper plugin development**

Low-level NMS with official Mojang names and pure Paper API, for any AI coding tool that reads `SKILL.md`

[![Paper](https://img.shields.io/badge/Paper-1.21.11%20%7C%2026.3-2ea44f)](https://papermc.io)
[![Java](https://img.shields.io/badge/Java-21%20%7C%2025-orange)](https://adoptium.net)
[![Skills](https://img.shields.io/badge/skills-49-blue)](https://mrpippi.github.io/MJP-Skills/docs/skills)
[![Agent Skills](https://img.shields.io/badge/format-Agent%20Skills-8a63d2)](https://agentskills.io)
[![Skills compile](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml/badge.svg)](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml)
[![License: MIT](https://img.shields.io/github/license/MrPippi/MJP-Skills)](LICENSE)

[**Documentation**](https://mrpippi.github.io/MJP-Skills) · [**Skill catalog**](https://mrpippi.github.io/MJP-Skills/docs/skills) · [**Changelog**](CHANGELOG.md)

English · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Português (BR)](README.pt-BR.md) · [Русский](README.ru.md)

</div>

---

MJP Skills gives AI coding tools a vetted playbook for Paper plugins: current NMS names, correct threads, and the API differences between versions. Smaller models gain the most. In our own small evaluation, Claude Haiku 5.5 passed 14 of 18 runs with the skills and 7 of 18 without; Claude Sonnet 5.6 passed almost everything either way (14 of 15 with, 15 of 15 without), so with a model of that level, treat the skills as checked reference code. One case where stronger models gained too: asked for a kit editor in everyday words, Claude Opus 5.6 and Sonnet 5.6 passed 6 of 6 runs with the skill and 0 of 6 without, always because of the same rare crash that loses the player's items. Method and limits: [`eval/`](eval/RESULTS.md).

Each skill is a `SKILL.md` with a code template, build setup, threading rules and fallbacks that the agent reads before it writes code.

## Highlights

- **Compile-verified**: CI compiles every complete template against both Paper **1.21.11** and **26.3** on each change; version-specific lines are marked inline.
- **Runtime-checked**: skills whose behavior can be checked on a server (worlds, recipes, item components, registries, commands, storage, GUIs, scoreboards, mob AI, the Folia scheduler) also run on a real Paper server, with a simulated online player or a real MySQL / MariaDB database where needed, and on Folia where it matters; the scenarios live in [`verify/runtime/`](verify/runtime).
- **Official Mojang names**: NMS code uses Paperweight userdev and the names Minecraft ships unobfuscated since 26.1.
- **Thread-safe by design**: each skill states which thread every call runs on (main, Netty IO or async).
- **Tool-agnostic**: the open [Agent Skills](https://agentskills.io) format works with Claude Code, OpenAI Codex, Cursor, GitHub Copilot, Gemini CLI and more.
- **Two tracks**: 16 NMS skills for low-level work and 33 Paper API skills that need only `paper-api`.
- **Readable docs**: every skill is also published on the [documentation site](https://mrpippi.github.io/MJP-Skills), in English and Traditional Chinese.

## Contents

- [Quick Start](#quick-start)
- [Skill Catalog](#skill-catalog)
- [How It Works](#how-it-works)
- [Compatibility](#compatibility)
- [Repository Structure](#repository-structure)
- [Contributing](#contributing)
- [License](#license)

---

## Quick Start

### 1. Install the skills

The [skills CLI](https://github.com/vercel-labs/skills) installs straight from this repository. You only need [Node.js](https://nodejs.org) for `npx`; there is no account or registration.

1. In your plugin project's root folder, run:

   ```bash
   npx skills add MrPippi/MJP-Skills
   ```

2. Choose the skills you want. The CLI detects your AI tools (Claude Code, Codex, Cursor, …) and asks which ones to install for, and whether to symlink (recommended) or copy.
3. Confirm the result with `npx skills list`.

Each skill bundles the build setup and threading rules it needs in its own `references/` folder, so installing a single skill works on its own.

| Goal | Command |
|------|---------|
| List the available skills | `npx skills add MrPippi/MJP-Skills --list` |
| Install one skill | `npx skills add MrPippi/MJP-Skills --skill paper-dialog-ui` |
| Install everything for specific tools, no prompts | `npx skills add MrPippi/MJP-Skills --skill '*' -a claude-code codex -y` |
| Install for all your projects (e.g. `~/.claude/skills/`) | add `-g` to any `add` command |
| Check for updates | `npx skills check` |
| Update installed skills | `npx skills update` |
| Install a tested release | `npx skills add MrPippi/MJP-Skills@v7.13.0 --skill paper-dialog-ui` |
| Remove a skill | `npx skills remove paper-dialog-ui` |

Updates are not automatic. `npx skills check` compares the Git commit recorded in `skills-lock.json` with the latest commit of this repository (not the release number), so any new commit on `main` shows up as an update. To use a tested version, install from a [release](https://github.com/MrPippi/MJP-Skills/releases) tag.

<details>
<summary>Manual install</summary>

Copy `MJP-Skills/.claude/skills/` into the folder your AI tool loads skills from:

| Tool | Common project path |
|------|---------------------|
| Claude Code | `.claude/skills/` |
| OpenAI Codex, Gemini CLI | `.agents/skills/` |
| Cursor | `.cursor/skills/` |
| GitHub Copilot | `.github/skills/` |

```bash
git clone https://github.com/MrPippi/MJP-Skills.git
cp -r MJP-Skills/.claude/skills .agents/skills   # adjust the target for your tool
```

</details>

> [!NOTE]
> Skill paths vary between tools and versions; check your tool's documentation. Many tools also read `.agents/skills/` as a shared location.

**Tool without Agent Skills support?** Point its instructions file (`AGENTS.md`, `.cursorrules`, `.github/copilot-instructions.md`, …) at the skills:

```markdown
Before writing Paper plugin code, find the matching skill in <skills-folder>/skills-registry.yml
(by trigger_keywords) and follow its SKILL.md, plus the files in its references/ folder.
```

### 2. Ask for what you need

Describe the feature in plain language. The tool matches your request against each skill's description and trigger keywords:

```text
"Send an action bar message to a player with a packet"
"Intercept ServerboundChatPacket and filter certain words"
"Create a custom Zombie entity with its own chase AI"
"Show a world border only this player can see"
```

---

## Skill Catalog

49 skills, all compile-verified against Paper 1.21.11 and 26.3. Browse them with filters and full templates on the [documentation site](https://mrpippi.github.io/MJP-Skills/docs/skills); the machine-readable index is [`Skills/skills-registry.yml`](Skills/skills-registry.yml).

### NMS (16 skills, requires Paperweight userdev)

| Category | Skill | What it does |
|----------|-------|--------------|
| Packets | [`nms-packet-sender`](Skills/nms/nms-packet-sender/SKILL.md) | Send custom clientbound packets to one player, a group or everyone |
| Packets | [`nms-packet-interceptor`](Skills/nms/nms-packet-interceptor/SKILL.md) | Intercept and modify packets in the Netty pipeline |
| Entities | [`nms-custom-entity`](Skills/nms/nms-custom-entity/SKILL.md) | Custom NMS entities with PathfinderGoal AI |
| Entities | [`nms-attribute-modifier`](Skills/nms/nms-attribute-modifier/SKILL.md) | Dynamic attributes with AttributeMap and AttributeModifier |
| Players | [`nms-player-profile`](Skills/nms/nms-player-profile/SKILL.md) | GameProfile skin injection for NPC appearance |
| Players | [`nms-fake-player`](Skills/nms/nms-fake-player/SKILL.md) | Client-less ServerPlayer fake players (bots) |
| Data | [`nms-nbt-manipulation`](Skills/nms/nms-nbt-manipulation/SKILL.md) | Read and write CompoundTag NBT on items, entities and block entities |
| Data | [`nms-data-component`](Skills/nms/nms-data-component/SKILL.md) | DataComponentType item components |
| World | [`nms-block-entity`](Skills/nms/nms-block-entity/SKILL.md) | Custom block entities on vanilla blocks, with persistent data and ticking |
| World | [`nms-chunk-access`](Skills/nms/nms-chunk-access/SKILL.md) | Direct LevelChunk and ChunkSection block access |
| World | [`nms-particle-effect`](Skills/nms/nms-particle-effect/SKILL.md) | Particle effects via ClientboundLevelParticlesPacket |
| Display | [`nms-scoreboard`](Skills/nms/nms-scoreboard/SKILL.md) | Scoreboards, objectives and teams |
| Display | [`nms-boss-event`](Skills/nms/nms-boss-event/SKILL.md) | Per-player boss bars with ServerBossEvent |
| UI | [`nms-custom-menu`](Skills/nms/nms-custom-menu/SKILL.md) | Container GUIs built on AbstractContainerMenu |
| Bridge | [`nms-reflection-bridge`](Skills/nms/nms-reflection-bridge/SKILL.md) | Reflection-based NMS access without Paperweight |
| Bridge | [`nms-version-adapter`](Skills/nms/nms-version-adapter/SKILL.md) | Adapter pattern for multi-version NMS support |

### Paper API (33 skills, requires only `paper-api`)

| Category | Skill | What it does |
|----------|-------|--------------|
| UI | [`paper-dialog-ui`](Skills/paper/paper-dialog-ui/SKILL.md) | Dialog API screens with callbacks on the main thread |
| UI | [`paper-chest-gui`](Skills/paper/paper-chest-gui/SKILL.md) | InventoryHolder chest GUIs with paging and click protection |
| UI | [`paper-menu-type-gui`](Skills/paper/paper-menu-type-gui/SKILL.md) | Portable vanilla workstations and merchant screens with MenuType |
| Data | [`paper-sqlite-repository`](Skills/paper/paper-sqlite-repository/SKILL.md) | SQLite repository with `user_version` migrations and a single writer thread |
| Data | [`paper-mysql-pool`](Skills/paper/paper-mysql-pool/SKILL.md) | MySQL/MariaDB pool with HikariCP: safe transactions, migrations and cross-server player data |
| Data | [`paper-config-lang`](Skills/paper/paper-config-lang/SKILL.md) | Immutable config objects, config versioning and MiniMessage language files |
| Data | [`paper-datapack-bundling`](Skills/paper/paper-datapack-bundling/SKILL.md) | Data packs shipped inside the plugin jar and enabled from a bootstrapper |
| Data | [`paper-item-storage`](Skills/paper/paper-item-storage/SKILL.md) | Item serialization, player vaults and backpacks without losing or duplicating items |
| Data | [`paper-temporary-inventory`](Skills/paper/paper-temporary-inventory/SKILL.md) | Lend a player other items (kit editors, arena loadouts) and give the real ones back after quit, death or a crash |
| Integration | [`paper-service-api`](Skills/paper/paper-service-api/SKILL.md) | Cross-plugin APIs through ServicesManager |
| Integration | [`paper-softdepend-hook`](Skills/paper/paper-softdepend-hook/SKILL.md) | Soft-dependency hooks for Vault and PlaceholderAPI |
| Integration | [`paper-embedded-http`](Skills/paper/paper-embedded-http/SKILL.md) | Embedded JSON HTTP API bound to localhost, with rate limiting |
| Integration | [`paper-discord-bridge`](Skills/paper/paper-discord-bridge/SKILL.md) | Two-way Discord chat bridge with only the JDK: webhooks out, Gateway in |
| Network | [`paper-packetevents-filter`](Skills/paper/paper-packetevents-filter/SKILL.md) | Packet filtering with PacketEvents or ProtocolLib |
| Network | [`paper-client-side-effects`](Skills/paper/paper-client-side-effects/SKILL.md) | Per-player world borders, time, weather and hidden players |
| Gameplay | [`paper-combat-tag`](Skills/paper/paper-combat-tag/SKILL.md) | PvP combat tagging with damage attribution and combat-logout handling |
| Gameplay | [`paper-safe-teleport`](Skills/paper/paper-safe-teleport/SKILL.md) | Safe-location search, random teleport, async teleport and cooldowns |
| Gameplay | [`paper-economy-ledger`](Skills/paper/paper-economy-ledger/SKILL.md) | Multi-currency ledger, escrow and a Vault economy provider |
| Gameplay | [`paper-registry-events`](Skills/paper/paper-registry-events/SKILL.md) | Custom enchantments and damage types from a bootstrapper, vanilla changes and tags |
| Gameplay | [`paper-data-components`](Skills/paper/paper-data-components/SKILL.md) | Item components without NMS: food, weapons, gliding, tooltips, with PDC item ids |
| Gameplay | [`paper-custom-recipes`](Skills/paper/paper-custom-recipes/SKILL.md) | Crafting, transmute and brewing recipes with one resync and reload handling |
| Commands | [`paper-brigadier-command`](Skills/paper/paper-brigadier-command/SKILL.md) | Brigadier commands registered via `LifecycleEvents.COMMANDS` |
| World | [`paper-disposable-world`](Skills/paper/paper-disposable-world/SKILL.md) | Disposable worlds and arena resets |
| World | [`paper-world-clock`](Skills/paper/paper-world-clock/SKILL.md) | Per-world clock pause, speed and time locks (26.3 only) |
| Threading | [`paper-folia-scheduler`](Skills/paper/paper-folia-scheduler/SKILL.md) | Paper and Folia scheduling with one code path: region, entity, global and async schedulers |
| Display | [`paper-display-entities`](Skills/paper/paper-display-entities/SKILL.md) | Holograms and animated item/block displays with TextDisplay and ItemDisplay, one copy guaranteed |
| Display | [`paper-scoreboard`](Skills/paper/paper-scoreboard/SKILL.md) | Per-player sidebars, name tag prefixes and tab order without flicker or NMS |
| Chat | [`paper-chat-renderer`](Skills/paper/paper-chat-renderer/SKILL.md) | Chat formats with AsyncChatEvent and per-viewer ChatRenderer: channels, ignore lists, mutes, safe player colors |
| Network | [`paper-resource-pack`](Skills/paper/paper-resource-pack/SKILL.md) | Resource packs sent during configuration and loaded before players join; required packs enforced |
| Integration | [`paper-proxy-messaging`](Skills/paper/paper-proxy-messaging/SKILL.md) | BungeeCord / Velocity plugin messaging: send players, player counts, server lists, cross-server Forward |
| Gameplay | [`paper-custom-advancements`](Skills/paper/paper-custom-advancements/SKILL.md) | Custom advancement tabs in a bundled data pack, awarded from Java, one JSON for both versions |
| Gameplay | [`paper-mob-goals`](Skills/paper/paper-mob-goals/SKILL.md) | Custom mob AI with the Mob Goal API: guards and escorts that survive restarts |
| Testing | [`paper-mockbukkit-testing`](Skills/paper/paper-mockbukkit-testing/SKILL.md) | JUnit tests with MockBukkit, no server needed: joins, commands, GUI clicks, ticks, a guard against silently skipped tests |

---

## How It Works

```text
Your request ──▶ skill description ──▶ SKILL.md ──▶ references/ ──▶ Generated code
                 (trigger keywords)     (template,     (build.gradle,
                                        inputs,        paper-plugin.yml,
                                        fallbacks)     threading, naming)
```

1. The agent matches your request to a skill through its description and trigger keywords.
2. It reads the skill's `SKILL.md` (inputs, outputs, thread-safety notes, fallback) and its code template: inline, or in `template.md` next to it for long skills, which `SKILL.md` indexes and tells the agent to read first. `examples.md` covers further scenarios.
3. It applies the platform build setup bundled in `references/`, generated from [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md) or [`Skills/paper-api/PLATFORM.md`](Skills/paper-api/PLATFORM.md).
4. It follows the threading and Mojang naming rules bundled in `references/`, generated from [`Skills/_shared/`](Skills/_shared).

For APIs beyond the templates, the [NMS quick reference](docs/paper-nms) covers packets, entities, the Netty pipeline and Bukkit ↔ NMS bridging.

---

## Compatibility

| Item | Supported |
|------|-----------|
| Minecraft / Paper | 1.21.11 and 26.3 (templates default to 26.3; 1.21.11 differences are marked `// @1.21.11:`) (`paper-world-clock` is 26.3 only) |
| Spigot | Not a target. Each `SKILL.md` states whether it is Paper only, core portable or works on Spigot (checked against Spigot-API 26.3) |
| Paper dev bundle | `1.21.11-R0.1-SNAPSHOT` / `26.3.build.277-stable` |
| Java | 21 (1.21.11) / 25 (26.3) |
| Build | Gradle 9.7.1+ (verified with 9.8.1), Groovy DSL |
| Paperweight userdev | `2.0.0-beta.24` (NMS skills only; no `reobfJar` needed) |
| Shadow (optional) | `com.gradleup.shadow` `9.6.1`, for multi-module builds (`nms-version-adapter`) |
| Soft dependencies | VaultAPI 1.7.1, PlaceholderAPI 2.12.3, packetevents 2.15.1, ProtocolLib 5.4.0, sqlite-jdbc 3.55.0.0 |

The canonical `build.gradle` and `paper-plugin.yml` templates live in the two `PLATFORM.md` files. Upgrading from the 1.21.x templates? See [CHANGELOG.md](CHANGELOG.md) and section 5 of [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md).

---

## Repository Structure

```text
MJP-Skills/
├── .claude/skills/           # Ready-to-copy skill folder (mirrors Skills/, except the PLATFORM folders)
├── Skills/                   # Canonical skill sources
│   ├── skills-registry.yml   # Index of all 49 skills (paper-nms + paper-api)
│   ├── _shared/              # Threading and naming rules shared by all skills
│   ├── paper-nms/PLATFORM.md # NMS build.gradle / paper-plugin.yml templates, version table
│   ├── paper-api/PLATFORM.md # Paper API build setup, soft-dependency coordinates
│   ├── nms/<skill-id>/       # SKILL.md + examples.md + references/ (16 NMS skills)
│   └── paper/<skill-id>/     # SKILL.md (+ template.md for long templates) + examples.md + references/ (33 Paper API skills)
├── scripts/                  # references/ sync, template extraction, catalog sync, runtime checks, dev bundle canary
├── verify/                   # Gradle project that compiles the extracted templates for each version
│   └── runtime/              # Real-server scenarios: probe plugins and expected checks per skill
├── eval/                     # Evaluation: the same tasks with and without the skills, and the results
├── docs/paper-nms/           # NMS API quick reference
├── web/                      # Next.js documentation site (static export to GitHub Pages)
├── CHANGELOG.md
└── CLAUDE.md                 # Maintainer instructions for AI agents working in this repo
```

---

## Contributing

Contributions are welcome. To add a skill:

1. Create `Skills/nms/<slug>/` or `Skills/paper/<slug>/` with `SKILL.md` and `examples.md` (at least two examples). Keep `SKILL.md` under about 800 lines; a longer template goes in `template.md` in the same folder.
2. Mirror it to the same path under `.claude/skills/`, then run `node scripts/sync-skill-references.mjs` to generate its `references/` folder (re-run it whenever a `PLATFORM.md` or `_shared/` file changes).
3. Add the entry to both `skills-registry.yml` files.
4. Add the site page `web/data/skills/<slug>.md` and its English body `web/data/skills/en/<slug>.md`, and a row to the skill tables in the eight READMEs, the Skills Index in `CLAUDE.md` and, for Paper API skills, the list in `Skills/paper-api/PLATFORM.md`. Then run `node scripts/sync-catalog.mjs` to update the skill counts; `npm test` checks the catalog with `--check`.
5. Make sure the templates compile against Paper 1.21.11 and 26.3. CI runs this on every pull request that touches `Skills/`; to run it locally (JDK 25 for 26.3, JDK 21 for 1.21.11):

   ```bash
   node scripts/extract-skill-java.mjs 26.3
   cd verify && ./gradlew compileSkills -Pmc=26.3
   ./gradlew testSkills -Pmc=26.3   # runs the JUnit tests of skills that use MockBukkit
   ```

6. Optional: if the behavior can be checked on a server without a real game client (a simulated online player is available), add a runtime scenario under `verify/runtime/` (see `CLAUDE.md`). CI runs it on a real Paper server, or on Folia when the scenario asks for it. Locally (this accepts the Minecraft EULA):

   ```bash
   cd verify && ./gradlew buildRuntimePlugins -Pmc=26.3 && cd ..
   node scripts/runtime-check.mjs 26.3 --accept-eula
   ```

[`CLAUDE.md`](CLAUDE.md) documents the full process and repository invariants. To work on the documentation site:

```bash
cd web
npm ci
npx tsc --noEmit   # type check
npm test           # tests (node:test + tsx)
npm run build      # static export to web/out/
```

CI runs the same checks on every pull request. See [`web/README.md`](web/README.md) for the site's stack and scripts.

---

## License

[MIT](LICENSE) © MrPippi

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
