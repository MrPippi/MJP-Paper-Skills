<!-- Generated from Skills/paper-nms/PLATFORM.md by scripts/sync-skill-references.mjs. Do not edit; change the source and re-run the script. -->

# Paper NMS Platform / Paper NMS 平台

This platform defines the base build setup for Paper NMS development, using Paperweight userdev and official Mojang names (vanilla has no longer been obfuscated since Minecraft 26.1). All code produced by the MJP-Paper-Skills NMS skills targets this platform by default.

- **MC versions**: **1.21.11** and **26.3** (both compile-verified; templates default to 26.3)
- **Java**: 1.21.11 → 21; 26.3 → 25 (minimum for Paper 26.x)
- **Build tool**: Gradle 9.7.1+ (Groovy DSL; 9.8.1 verified) — paperweight userdev 2.0.0-beta.24 requires Gradle 9.7.1 or newer
- **Naming**: official Mojang names (via Paperweight userdev 2.0.0-beta.24, pre-release)
- **Javadoc**: https://jd.papermc.io/paper/26.3/ | https://jd.papermc.io/paper/1.21.11/

### Version Difference Annotation Convention

Templates default to the 26.3 API. For a line that is written differently on 1.21.11, the replacement code is appended at the end of the line:

```text
CustomZombie zombie = new CustomZombie(EntityTypes.ZOMBIE, level); // @1.21.11: CustomZombie zombie = new CustomZombie(EntityType.ZOMBIE, level);
```

- When targeting 1.21.11, replace that line with the code after `// @1.21.11:`
- A code block that applies to a single version only starts with `// @only 26.3` or `// @only 1.21.11`
- The verification flow applies these substitutions and then compiles against both dev bundles separately

---

## 1. `build.gradle` Template

```groovy
plugins {
    id 'java'
    id 'io.papermc.paperweight.userdev' version '2.0.0-beta.24'
}

group = 'com.example'
version = '1.0.0'

repositories {
    mavenCentral()
    maven { url = 'https://repo.papermc.io/repository/maven-public/' }
}

dependencies {
    // Paperweight provides Mojang-mapped Paper + NMS API
    paperweight.paperDevBundle('26.3.build.277-stable')
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    compileJava {
        options.encoding = 'UTF-8'
        options.release.set(25)
    }

    // Paper 1.20.5+ does not need reobfJar; use the assemble output directly (build/libs/*.jar)
    // If the shadow plugin is applied (id 'com.gradleup.shadow'), also add:
    //   assemble { dependsOn 'shadowJar' }
    // Declaring dependsOn 'shadowJar' without shadow applied makes assemble fail (Task 'shadowJar' not found)

    processResources {
        filteringCharset = 'UTF-8'
        filesMatching('paper-plugin.yml') {
            expand(
                name: project.name,
                version: project.version,
                description: project.description ?: ''
            )
        }
    }
}
```

**1.21.11 version**: change three places in the template above (verified with a real build)

| Item | 26.3 (default) | 1.21.11 |
|------|-------------|---------|
| `paperweight.paperDevBundle(...)` | `'26.3.build.277-stable'` | `'1.21.11-R0.1-SNAPSHOT'` |
| `JavaLanguageVersion.of(...)` / `options.release.set(...)` | `25` | `21` |
| `api-version` in `paper-plugin.yml` | `'26.3'` | `'1.21.11'` |

---

## 2. `settings.gradle` Template

```groovy
rootProject.name = 'my-nms-plugin'
```

---

## 3. `paper-plugin.yml` Template

```yaml
name: ${name}
version: '${version}'
main: com.example.MyNmsPlugin
api-version: '26.3'
description: '${description}'
author: YourName
```

> `paper-plugin.yml` is the default here because it offers a bootstrapper and a plugin loader. NMS access itself does not need it: `plugin.yml` works too. Neither file makes your plugin load before others; declare that order under `dependencies`.

---

## 4. Main Class Template

```java
package com.example;

import org.bukkit.plugin.java.JavaPlugin;
import net.minecraft.server.MinecraftServer;

@SuppressWarnings("UnstableApiUsage")
public final class MyNmsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        MinecraftServer server = MinecraftServer.getServer();
        getLogger().info("NMS server: " + server.getServerVersion());
    }

    @Override
    public void onDisable() {
        // Clean up Netty handlers, entity registration, etc.
    }
}
```

---

## 5. NMS Version Table

| Paper build version | MC version | CraftBukkit package | ServerPlayer location |
|--------------|--------|--------------------|----------------------|
| `1.21.11-R0.1-SNAPSHOT` (**verified**) | 1.21.11 | `org.bukkit.craftbukkit` | `net.minecraft.server.level.ServerPlayer` |
| `26.1.2.build.<n>-stable` | 26.1.2 | `org.bukkit.craftbukkit` | same as above |
| `26.2.build.135-stable` (no longer verified; last 26.2 build) | 26.2 | `org.bukkit.craftbukkit` | same as above |
| `26.3.build.277-stable` (**default, verified**) | 26.3 | `org.bukkit.craftbukkit` | same as above |

> From 26.x on, the Paper dev bundle version format changed to `<MC version>.build.<build number>-<channel>` (no longer `-R0.1-SNAPSHOT`). The latest build can be looked up at
> https://repo.papermc.io/repository/maven-public/io/papermc/paper/dev-bundle/maven-metadata.xml

> Paper 1.20.5+ removed CraftBukkit's version-number relocation, so the package is always `org.bukkit.craftbukkit` (no `v1_21_R1` suffix); `v1_xx_Rx` only exists on Spigot and Paper 1.20.4 and earlier.
>
> Main differences from 1.21.11 → 26.x: `ServerBossEvent` constructor gains a UUID, vanilla entity constants moved to `EntityTypes`, `ServerboundInteractPacket` became a record with `ServerboundAttackPacket` split out, `ClientboundExplodePacket` constructor reworked (templates mark these with `// @1.21.11:` or `// @only`).
>
> Changes from 26.2 → 26.3 that affect the templates (26.2 is no longer a verified target; 26.2 users can follow the 26.3 code except for these lines):
> - `LivingEntity#swing(InteractionHand)` was removed; use `swing(hand, SwingAnimation.DEFAULT, false)` (`net.minecraft.world.item.component.SwingAnimation`; the `boolean` is `sendToSwingingEntity`, which the old one-argument form passed as `false`)
> - Packets: `ServerboundSwingPacket` was replaced by the field-less `ServerboundPunchPacket`; `ClientboundAnimatePacket` lost its swing actions (swings now use `ClientboundSwingAnimationPacket`); `ClientboundExplodePacket` gained a trailing `boolean playSound`; new `ClientboundSwingAnimationPacket`, `ClientboundPostEffectsPacket`, `ClientboundAddTransientBlockPacket`
> - Item components: `minecraft:swing_animation` and `minecraft:map_color` were removed; `attack_animation`, `interact_animation`, `mob_visibility`, `villager_food` and others were added (see `nms-data-component`)
> - Block entity NBT: block states are saved as `id` / `properties` (was `Name` / `Properties`); signs gained `allow_op_features`; furnace and brewing stand timers are ints; decorated pot `sherds` is an object
> - Upgrading a world to 26.3 is one-way; back up before testing a plugin on a copy of a production world
>
> Common NMS changes when upgrading from 1.21.3 and earlier to 1.21.11 / 26.x (all skill templates already account for them):
> - `ResourceLocation` → `Identifier`; vanilla `EntityType.XXX` constants moved to `EntityTypes`; `Entity.moveTo()` → `snapTo()`; `Level.isClientSide` field → `isClientSide()`
> - Entity and BlockEntity serialization now uses `ValueOutput` / `ValueInput`; `CompoundTag.getXxx(key)` returns `Optional` (plus `getXxxOr(key, default)`)
> - `Component.Serializer` removed; Adventure ↔ NMS now uses `PaperAdventure.asVanilla()` / `asAdventure()`
> - authlib: `GameProfile` became a record (`id()` / `name()` / `properties()`); player profile lookup now uses `MinecraftServer.services()`
> - Some mob classes moved into subpackages (e.g. `net.minecraft.world.entity.monster.zombie.Zombie`)

---

## 6. `@SuppressWarnings("UnstableApiUsage")`

Every class that accesses NMS must have this annotation. The Paper NMS API is marked unstable and the compiler warns; `@SuppressWarnings("UnstableApiUsage")` suppresses the warning without affecting runtime.

```java
@SuppressWarnings("UnstableApiUsage")
public class MyHandler { ... }
```

---

## 7. Deployment Differences (vs a regular Paper plugin)

| Item | Regular Paper plugin | NMS plugin |
|------|------------------|-----------|
| Build plugin | `java`, `shadow` (optional) | `paperweight.userdev` |
| Mappings source | Bukkit/Paper API | Paper + NMS (Mojang-mapped) |
| Deployment artifact | `build/libs/*.jar` | `build/libs/*.jar` (no reobf needed) |
| Version compatibility | Broad (api-version) | Narrow (recompile for each MC version) |

---

## 8. NMS Confinement & Version Guard

NMS is the part of a plugin most likely to break across versions (even across Paper builds of the same version). All NMS skills follow these rules:

| Rule | Approach |
|------|------|
| Single package | Only the `.../nms/` package may import `net.minecraft` / `org.bukkit.craftbukkit`; guard this with a source-scanning test (see `nms-fake-player` example 3) |
| No NMS types in public signatures | Expose only Bukkit types, so other classes can hold them safely and nothing fails at load time on a version mismatch |
| Version guard disables only that feature | The guard class only compares `Bukkit.getMinecraftVersion()` and never touches NMS; catch `LinkageError` on the first NMS call, disable only that feature, and log once |
| No server classes in the jar | Add a check such as `verifyNoServerClassesInJar` to make sure `net/minecraft/`, `org/bukkit/craftbukkit/`, `com/mojang/` are not bundled |
| Look for a Paper API first | Don't write NMS for anything achievable with the Paper API or PacketEvents (see `Skills/paper/`) |

---

## 9. Spigot Compatibility

Every NMS skill except `nms-reflection-bridge` is **Paper only**:

- The Paperweight dev bundle exists only for Paper; Spigot plugins cannot use it.
- Paper hard-forked from Spigot on 2024-12-13 and no longer pulls new Spigot API, so CraftBukkit internals of the two servers drift apart.
- From 26.1 on, neither Mojang nor Spigot ships obfuscated server jars, and Paper dropped its remapper. Plugins built against Spigot-mapped (obfuscated) names do not run on 26.x at all.
- Spigot 26.3 runs on Java 25 or 26 (`javaVersions` in `hub.spigotmc.org/versions/26.3.json`).

Each `SKILL.md` states its Spigot status in its version section. `nms-reflection-bridge` looks up Mojang names, so it cannot work on obfuscated Spigot (1.21.11 and earlier). Spigot 26.x is not verified by this repository: test on a server built with BuildTools `--rev 26.3` before you promise support.

---

## 10. Related Skills

| Skill ID | Purpose |
|--------|------|
| `nms-packet-sender` | Send custom packets |
| `nms-packet-interceptor` | Netty pipeline packet interception |
| `nms-custom-entity` | Custom NMS entities + AI |
| `nms-block-entity` | Custom block entities on vanilla blocks |
| `nms-fake-player` | Fake players without a client (bots) |
| `nms-player-profile` | GameProfile skins for NPCs |
| `nms-nbt-manipulation` | NBT of items, entities and block entities |
| `nms-data-component` | Item data components |
| `nms-attribute-modifier` | Attributes and modifiers |
| `nms-custom-menu` | Custom container menus |
| `nms-scoreboard` | Packet sidebars and teams |
| `nms-boss-event` | Boss bars per player |
| `nms-particle-effect` | Particle packets |
| `nms-chunk-access` | Direct chunk and section access |
| `nms-reflection-bridge` | Reflection without Paperweight |
| `nms-version-adapter` | Multi-version adapter pattern |

For common needs that do not require NMS (Dialog, SQLite, cross-plugin API, packet filtering, etc.), see [`Skills/paper-api/PLATFORM.md`](https://github.com/MrPippi/MJP-Paper-Skills/blob/main/Skills/paper-api/PLATFORM.md).

---

## 11. Further Reference

- **Paperweight docs**: https://github.com/PaperMC/paperweight
- **Paper development guide**: https://docs.papermc.io/paper/dev/getting-started/paper-plugins
- **NMS sources**: inside the dev bundle output, see [`_shared/nms-obfuscation.md`](nms-obfuscation.md)
