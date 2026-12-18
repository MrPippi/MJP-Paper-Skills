---
name: nms-attribute-modifier
description: "透過 NMS AttributeMap/AttributeModifier 動態修改實體屬性（MAX_HEALTH、ATTACK_DAMAGE 等）（Paper NMS + Mojang-mapped）/ Dynamically modify entity attributes via NMS AttributeMap/AttributeModifier"
---

# NMS Attribute Modifier

## Skill Name

`nms-attribute-modifier`

## Purpose

Precisely control entity attributes through NMS `AttributeMap`, `AttributeInstance`, and `AttributeModifier`. Supports additive and multiplicative modifiers and base value changes, enabling RPG equipment bonuses and Buff/Debuff systems.

### Alternatives

The Paper API `org.bukkit.attribute.AttributeInstance` (`addModifier`, `addTransientModifier`, `removeModifier(Key)`, `setBaseValue`) covers the same operations on both targets. Use it unless you already hold an NMS entity and a `Holder<Attribute>`; this skill adds no capability beyond that.

## NMS Version Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- Mojang official names (Minecraft is no longer obfuscated since 26.1)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper (see `references/paper-nms-platform.md` §9)

## Triggers

- 「attribute modifier」「屬性修改」「AttributeMap」「動態屬性」「entity attribute」
- 「MAX_HEALTH」「ATTACK_DAMAGE」「MOVEMENT_SPEED」「屬性加成」
- 「Buff Debuff」「nms attribute」「attribute instance」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `package_name` | `com.example.rpg` | Package for the generated classes |
| `class_name` | `AttributeUtil` | Utility class name |

## Outputs

- `AttributeUtil.java` — attribute read/write utility
- `ModifierBuilder.java` — AttributeModifier builder

## Build Setup

See [`references/paper-nms-platform.md`](references/paper-nms-platform.md). Key dependency:

```groovy
dependencies {
    paperweight.paperDevBundle('26.3.build.277-stable')
}
```

## Code Template

### `AttributeUtil.java`

```java
package com.example.rpg;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.entity.LivingEntity;

import java.util.Optional;

@SuppressWarnings("UnstableApiUsage")
public final class AttributeUtil {

    private AttributeUtil() {}

    /** Gets the attribute instance (returns empty if the entity does not support the attribute). */
    public static Optional<AttributeInstance> getInstance(
            LivingEntity entity, Holder<Attribute> attribute) {
        net.minecraft.world.entity.LivingEntity nms = ((CraftLivingEntity) entity).getHandle();
        return Optional.ofNullable(nms.getAttribute(attribute));
    }

    /** Reads the final attribute value (after all modifiers are applied). */
    public static double getValue(LivingEntity entity, Holder<Attribute> attribute) {
        return getInstance(entity, attribute)
            .map(AttributeInstance::getValue)
            .orElse(0.0);
    }

    /** Reads the attribute base value (excluding modifiers). */
    public static double getBaseValue(LivingEntity entity, Holder<Attribute> attribute) {
        return getInstance(entity, attribute)
            .map(AttributeInstance::getBaseValue)
            .orElse(0.0);
    }

    /** Sets the attribute base value. */
    public static void setBaseValue(LivingEntity entity, Holder<Attribute> attribute, double value) {
        getInstance(entity, attribute).ifPresent(inst -> inst.setBaseValue(value));
    }

    /**
     * Adds a temporary modifier, replacing one with the same id. It is never saved, so a buff cannot outlive a crash or a missed
     * removal; add it again when the player joins or respawns.
     */
    public static void addModifier(LivingEntity entity, Holder<Attribute> attribute,
                                   AttributeModifier modifier) {
        getInstance(entity, attribute).ifPresent(inst -> {
            inst.removeModifier(modifier.id());   // also one that was saved permanently earlier
            inst.addTransientModifier(modifier);
        });
    }

    /**
     * Adds a modifier that is saved with the entity and stays until {@link #removeModifier} is called, even after the plugin is gone.
     * For mobs that must keep it across chunk unloads; a player still loses it on death.
     */
    public static void addPermanentModifier(LivingEntity entity, Holder<Attribute> attribute,
                                            AttributeModifier modifier) {
        getInstance(entity, attribute).ifPresent(inst -> {
            inst.removeModifier(modifier.id());
            inst.addPermanentModifier(modifier);
        });
    }

    /** Removes the AttributeModifier with the given id (since 1.21 the modifier id is an Identifier (called ResourceLocation before 1.21.11), no longer a UUID). */
    public static void removeModifier(LivingEntity entity, Holder<Attribute> attribute,
                                      net.minecraft.resources.Identifier id) {
        getInstance(entity, attribute).ifPresent(inst -> inst.removeModifier(id));
    }

    /** Removes all modifiers (keeps only the base value). */
    public static void clearModifiers(LivingEntity entity, Holder<Attribute> attribute) {
        getInstance(entity, attribute).ifPresent(inst ->
            inst.getModifiers().forEach(m -> inst.removeModifier(m.id())));
    }

    // ─── Shortcuts for common attributes ───────────────────────────────────────────

    public static double getMaxHealth(LivingEntity e) { return getValue(e, Attributes.MAX_HEALTH); }
    public static void setMaxHealth(LivingEntity e, double v) { setBaseValue(e, Attributes.MAX_HEALTH, v); }

    public static double getAttackDamage(LivingEntity e) { return getValue(e, Attributes.ATTACK_DAMAGE); }
    public static void setAttackDamage(LivingEntity e, double v) { setBaseValue(e, Attributes.ATTACK_DAMAGE, v); }

    public static double getMovementSpeed(LivingEntity e) { return getValue(e, Attributes.MOVEMENT_SPEED); }
    public static void setMovementSpeed(LivingEntity e, double v) { setBaseValue(e, Attributes.MOVEMENT_SPEED, v); }
}
```

### `ModifierBuilder.java`

```java
package com.example.rpg;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * AttributeModifier builder.
 *
 * Operations, applied in this order:
 *  ADD_VALUE             — base = baseValue + sum of all amounts
 *  ADD_MULTIPLIED_BASE   — total = base + base * amount, for each modifier (they add up: two of +0.5 give x2.0)
 *  ADD_MULTIPLIED_TOTAL  — total = total * (1 + amount), for each modifier (they multiply: two of +0.5 give x2.25)
 */
public final class ModifierBuilder {

    private ModifierBuilder() {}

    /** Creates an addition modifier (e.g. +5 attack damage). */
    public static AttributeModifier addition(String namespace, String path, double amount) {
        return new AttributeModifier(
            Identifier.fromNamespaceAndPath(namespace, path),
            amount,
            AttributeModifier.Operation.ADD_VALUE
        );
    }

    /** Creates a multiply-base modifier (e.g. 0.1 = +10% of the base value including all additions). */
    public static AttributeModifier multiplyBase(String namespace, String path, double multiplier) {
        return new AttributeModifier(
            Identifier.fromNamespaceAndPath(namespace, path),
            multiplier,
            AttributeModifier.Operation.ADD_MULTIPLIED_BASE
        );
    }

    /** Creates a multiply-total modifier (e.g. x1.1 after everything else is calculated). */
    public static AttributeModifier multiplyTotal(String namespace, String path, double multiplier) {
        return new AttributeModifier(
            Identifier.fromNamespaceAndPath(namespace, path),
            multiplier,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/
├── MyNmsPlugin.java
└── rpg/
    ├── AttributeUtil.java
    └── ModifierBuilder.java
```

## Thread Safety

- ⚠️ `AttributeInstance` operations **must be called on the main thread** (NMS entity state is not thread-safe)
- ✅ `ModifierBuilder` methods only build data and can be called from any thread
- See [`references/nms-threading.md`](references/nms-threading.md)

## Fallback

| Error | Cause | Solution |
|------|------|------|
| `getInstance` returns empty | The entity does not support the attribute | Verify the EntityType supports it (e.g. Cow has no ATTACK_DAMAGE) |
| Modifier has no effect | Wrong Operation chosen | Check the Operation descriptions and pick the correct calculation |
| Player's bonus is gone after death or rejoining | Temporary modifiers are not saved with the player, and respawn handling can reset a player's attributes. `EntitySpawnEvent` does not fire for respawns | Apply it again in `PlayerPostRespawnEvent` and `PlayerJoinEvent` (for mobs, `EntityAddToWorldEvent`) |
| A buff never ends | It was added permanently and the server stopped before the removal task ran, so it was saved with the player | Use `addModifier` (temporary); `removeModifier` with the same id clears the saved one |
| `IllegalArgumentException: Modifier is already applied on this attribute!` | `AttributeInstance#addTransientModifier` / `addPermanentModifier` called directly with an id that exists | Use the `AttributeUtil` methods, which remove it first |
