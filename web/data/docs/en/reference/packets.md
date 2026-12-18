# NMS Packet Reference

Applicable versions: Paper 1.21.11 / 26.3 (Mojang official names; vanilla is no longer obfuscated since 26.1). Where the two versions differ, the code is marked with an end-of-line `// @1.21.11:` comment or a `// @only <version>` block.
Package root: `net.minecraft.network.protocol`

> For packet sending usage, see `Skills/nms/nms-packet-sender/SKILL.md`
> For packet interception usage, see `Skills/nms/nms-packet-interceptor/SKILL.md`
> For threading rules, see `Skills/_shared/nms-threading.md`

---

## Clientbound Packets (Server → Client)

### Display

#### `ClientboundSetActionBarTextPacket`
```java
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.chat.Component;

// Construct
ClientboundSetActionBarTextPacket packet =
    new ClientboundSetActionBarTextPacket(Component.literal("Hello"));
```
| Field | Type | Description |
|------|------|------|
| `text` | `Component` | Text shown in the action bar |

---

#### `ClientboundSetTitleTextPacket`
```java
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;

ClientboundSetTitleTextPacket packet =
    new ClientboundSetTitleTextPacket(Component.literal("§6Boss fight begins!"));
```

---

#### `ClientboundSetSubtitleTextPacket`
```java
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;

ClientboundSetSubtitleTextPacket packet =
    new ClientboundSetSubtitleTextPacket(Component.literal("Ready?"));
```

---

#### `ClientboundSetTitlesAnimationPacket`
Controls the fade-in/stay/fade-out times of the title (unit: ticks).
```java
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;

// fadeIn=10, stay=70, fadeOut=20 ticks
ClientboundSetTitlesAnimationPacket packet =
    new ClientboundSetTitlesAnimationPacket(10, 70, 20);
```

---

#### `ClientboundClearTitlesPacket`
```java
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;

// resetTimes=true also resets the timers
ClientboundClearTitlesPacket packet = new ClientboundClearTitlesPacket(true);
```

---

### Entity

#### `ClientboundSetEntityDataPacket`
Syncs the entity's DataTracker metadata (name, glowing, silent, etc.).
```java
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;

// Get a snapshot of the entity's entityData
List<SynchedEntityData.DataValue<?>> packedItems = entity.getEntityData().packAll();
if (packedItems != null) {
    ClientboundSetEntityDataPacket packet =
        new ClientboundSetEntityDataPacket(entity.getId(), packedItems);
}
```
| Field | Type | Description |
|------|------|------|
| `id` | `int` | NMS entity ID |
| `packedItems` | `List<SynchedEntityData.DataValue<?>>` | Metadata list |

---

#### `ClientboundSetEntityMotionPacket`
```java
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

ClientboundSetEntityMotionPacket packet =
    new ClientboundSetEntityMotionPacket(entity.getId(), entity.getDeltaMovement());
// Or specify the velocity manually
ClientboundSetEntityMotionPacket packet2 =
    new ClientboundSetEntityMotionPacket(entity.getId(), new Vec3(0.0, 0.5, 0.0));
```

---

#### `ClientboundSetEquipmentPacket`
```java
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.world.entity.EquipmentSlot;
import com.mojang.datafixers.util.Pair;

List<Pair<EquipmentSlot, net.minecraft.world.item.ItemStack>> slots = List.of(
    Pair.of(EquipmentSlot.MAINHAND, swordItemStack)
);
ClientboundSetEquipmentPacket packet =
    new ClientboundSetEquipmentPacket(entity.getId(), slots);
```

---

#### `ClientboundEntityEventPacket`
Triggers client-side entity events (death, hearts, breaking equipment and so on). Use the constants in `net.minecraft.world.entity.EntityEvent` instead of raw numbers.
```java
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.EntityEvent;

ClientboundEntityEventPacket packet =
    new ClientboundEntityEventPacket(entity, EntityEvent.IN_LOVE_HEARTS);
```

Common constants:

| Constant | ID | Use |
|------|----|------|
| `DEATH` | 3 | Death animation |
| `TAMING_FAILED` / `TAMING_SUCCEEDED` | 6 / 7 | Taming failed / succeeded |
| `OFFER_FLOWER` | 11 | Iron golem offers a flower |
| `VILLAGER_ANGRY` / `VILLAGER_HAPPY` | 13 / 14 | Villager mood particles |
| `WITCH_HAT_MAGIC` | 15 | Magic particles on a witch's hat |
| `IN_LOVE_HEARTS` | 18 | Breeding hearts |
| `PROTECTED_FROM_DEATH` | 35 | Totem of undying |
| `MAINHAND_BREAK` | 47 | Main-hand item breaks |
| `POOF` | 60 | Disappearing smoke |

The hurt animation is not part of this packet: use `ClientboundHurtAnimationPacket`.

---

#### `ClientboundTeleportEntityPacket`
```java
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.PositionMoveRotation;

ClientboundTeleportEntityPacket packet = ClientboundTeleportEntityPacket.teleport(
    entity.getId(), PositionMoveRotation.of(entity), java.util.Set.of(), entity.onGround());
```

---

### World

#### `ClientboundLevelParticlesPacket`
```java
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.core.particles.ParticleTypes;

ClientboundLevelParticlesPacket packet = new ClientboundLevelParticlesPacket(
    ParticleTypes.FLAME,   // Particle type
    true,                  // overrideLimiter: also show at long range
    false,                 // alwaysShow: ignore the client's "Particles: Decreased" setting (added in 1.21.4+)
    x, y, z,              // Center coordinates
    0.5f, 0.5f, 0.5f,     // Random offset range
    0.0f,                  // speed (affects initial particle velocity)
    10                     // Count (0: the offset becomes a direction, speed its multiplier, one particle)
);
```

> 26.3 has a second constructor with separate `xMaxSpeed` / `yMaxSpeed` / `zMaxSpeed` and a `RandomizationType` (`DEFAULT`, `ALTERNATIVE`, `ALTERNATIVE_WITH_SPEED`); the form above works on both versions.

Common particle types (`ParticleTypes.xxx`):

| Constant | Effect |
|------|------|
| `FLAME` | Flame |
| `HEART` | Heart |
| `EXPLOSION` | Explosion |
| `SMOKE` | Smoke |
| `END_ROD` | End rod particles |
| `ENCHANT` | Enchantment particles |
| `HAPPY_VILLAGER` | Green stars |
| `ANGRY_VILLAGER` | Black stars |
| `CRIT` | Critical hit particles |
| `SOUL_FIRE_FLAME` | Soul fire flame |
| `DRAGON_BREATH` | Dragon's breath |

---

#### `ClientboundBlockUpdatePacket`
```java
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

ClientboundBlockUpdatePacket packet = new ClientboundBlockUpdatePacket(
    new BlockPos(x, y, z),
    Blocks.STONE.defaultBlockState()
);
```

---

#### `ClientboundExplodePacket`

> The class name is `ClientboundExplodePacket` (not ~~ClientboundExplosionPacket~~). This constructor changed in both 1.21.2 and 26.x; the following is the 26.3 version (26.3 appended `boolean playSound`; on 26.2 drop the last argument; the 1.21.11 constructor differs further).

```java
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.phys.Vec3;

// Client-side-only explosion effect; does not destroy blocks
ClientboundExplodePacket packet = new ClientboundExplodePacket(
    new Vec3(x, y, z),                 // Center coordinates
    3.0f,                              // Radius (affects visual effect)
    0,                                 // Number of affected blocks (0 = destroys nothing)
    java.util.Optional.empty(),        // Player knockback
    ParticleTypes.EXPLOSION_EMITTER,   // Explosion particles
    SoundEvents.GENERIC_EXPLODE,       // Sound
    WeightedList.of(),                 // Block debris particles (empty = none)
    true                               // playSound: whether to play the sound (added in 26.3)
);
```

---

### Player State

#### `ClientboundSetHealthPacket`
```java
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;

// health: 0.0–20.0, foodLevel: 0–20, saturation: 0.0–5.0
ClientboundSetHealthPacket packet =
    new ClientboundSetHealthPacket(20.0f, 20, 5.0f);
```

---

#### `ClientboundSetExperiencePacket`
```java
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;

// progress: 0.0–1.0 (progress bar), totalExp: total experience, level: level
ClientboundSetExperiencePacket packet =
    new ClientboundSetExperiencePacket(0.5f, 100, 10);
```

---

#### `ClientboundContainerSetSlotPacket`
```java
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.inventory.InventoryMenu;

// The player inventory is containerId 0 (InventoryMenu.CONTAINER_ID); other menus use menu.containerId
InventoryMenu menu = serverPlayer.inventoryMenu;
ClientboundContainerSetSlotPacket packet = new ClientboundContainerSetSlotPacket(
    menu.containerId,
    menu.incrementStateId(),   // the server gets the stateId the same way for its own slot updates
    slotIndex,                 // slot number of InventoryMenu, see below
    nmsItemStack
);
```

| `InventoryMenu` slot | Content |
|------|------|
| 0 | Crafting result |
| 1–4 | Crafting grid |
| 5–8 | Helmet, chestplate, leggings, boots |
| 9–35 | Inventory |
| 36–44 | Hotbar |
| 45 | Offhand |

> The item on the cursor has its own `ClientboundSetCursorItemPacket`. If you only want the player to see the correct inventory, use `Player#updateInventory()` from the Paper API.

---

### Network

#### `ClientboundCustomPayloadPacket` (Plugin Message)
```java
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.DiscardedPayload;
import net.minecraft.resources.Identifier;

Identifier channel = Identifier.fromNamespaceAndPath("myplugin", "sync");
byte[] data = /* your data */;

// 1.20.5+: CustomPacketPayload changed to type() + StreamCodec; for raw bytes on an arbitrary channel use Paper's DiscardedPayload
ClientboundCustomPayloadPacket packet =
    new ClientboundCustomPayloadPacket(new DiscardedPayload(channel, data));
```

---

#### `ClientboundDisconnectPacket`
```java
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket; // Moved to common in 1.20.2+

// Kick during the Game phase
ClientboundDisconnectPacket packet =
    new ClientboundDisconnectPacket(Component.literal("You were kicked"));
```

---

### Added in 26.3

| Packet | Constructor | Vanilla use |
|------|--------|----------|
| `ClientboundSwingAnimationPacket` | `(Entity entity, InteractionHand hand, SwingAnimation animation)` | Swing animation sent by `LivingEntity#swing(hand, animation, ...)`. Since 26.3 `ClientboundAnimatePacket` only has `WAKE_UP` / `CRITICAL_HIT` / `MAGIC_CRITICAL_HIT`; swings use this packet |
| `ClientboundPostEffectsPacket` | `(List<Identifier> postEffects)` (common protocol) | Sets the player's screen post effects; the Paper API is `Player#postEffects()` (see `paper-client-side-effects`) |
| `ClientboundAddTransientBlockPacket` | `(BlockPos pos, BlockState blockState)` | Sent to tracking players when a falling block (`FallingBlockEntity`) lands |

On the serverbound side, 26.3 replaced `ServerboundSwingPacket` with the field-less `ServerboundPunchPacket` (see Player Action below).

---

## Serverbound Packets (Client → Server)

### Movement

#### `ServerboundMovePlayerPacket` Family

| Class | Data sent |
|------|---------|
| `ServerboundMovePlayerPacket.Pos` | Position (x, y, z) + onGround |
| `ServerboundMovePlayerPacket.PosRot` | Position + rotation (yaw, pitch) + onGround |
| `ServerboundMovePlayerPacket.Rot` | Rotation only + onGround |
| `ServerboundMovePlayerPacket.StatusOnly` | onGround state only |

All four also carry `horizontalCollision` (whether the player touches a block sideways).

Interception example:
```java
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

if (msg instanceof ServerboundMovePlayerPacket.PosRot move) {
    double x = move.getX(player.getX());
    double y = move.getY(player.getY());
    double z = move.getZ(player.getZ());
    float yaw = move.getYRot(player.getYRot());
}
```

---

### Interaction

#### `ServerboundInteractPacket` / `ServerboundAttackPacket`
**26.2+**: `ServerboundInteractPacket` became a record, and attacking was split into a separate `ServerboundAttackPacket`.

```java
// @only 26.3
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

if (msg instanceof ServerboundInteractPacket interact) {
    int entityId = interact.entityId();
    InteractionHand hand = interact.hand();      // MAIN_HAND / OFF_HAND
    Vec3 location = interact.location();         // Interaction point (relative to the entity)
    boolean sneaking = interact.usingSecondaryAction();
} else if (msg instanceof ServerboundAttackPacket attack) {
    int entityId = attack.entityId();
}
```

**1.21.11**: the same `ServerboundInteractPacket` covers both interaction and attack, distinguished through `dispatch(Handler)`.

```java
// @only 1.21.11
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

if (msg instanceof ServerboundInteractPacket interact) {
    int entityId = interact.getEntityId();
    boolean sneaking = interact.isUsingSecondaryAction();
    interact.dispatch(new ServerboundInteractPacket.Handler() {
        @Override public void onInteraction(InteractionHand hand) { /* Right-click entity */ }
        @Override public void onInteraction(InteractionHand hand, Vec3 location) { /* Right-click entity (with interaction point) */ }
        @Override public void onAttack() { /* Left-click attack */ }
    });
}
```

#### `ServerboundUseItemPacket`
```java
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;

if (msg instanceof ServerboundUseItemPacket use) {
    InteractionHand hand = use.hand(); // @1.21.11: InteractionHand hand = use.getHand();
}
```

---

### Chat

#### `ServerboundChatPacket`
```java
import net.minecraft.network.protocol.game.ServerboundChatPacket;

if (msg instanceof ServerboundChatPacket chat) {
    String message = chat.message(); // Chat text
    // chat.timeStamp()  — message timestamp
}
```

#### `ServerboundChatCommandPacket`
```java
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;

if (msg instanceof ServerboundChatCommandPacket cmd) {
    String command = cmd.command(); // Command string without the "/"
}
```

---

### Player Action

#### `ServerboundPlayerActionPacket`
```java
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;

if (msg instanceof ServerboundPlayerActionPacket action) {
    Action type = action.getAction();
    // Action.START_DESTROY_BLOCK   — start mining
    // Action.STOP_DESTROY_BLOCK    — stop mining
    // Action.ABORT_DESTROY_BLOCK   — cancel mining
    // Action.DROP_ALL_ITEMS        — drop the whole stack (Q+Ctrl)
    // Action.DROP_ITEM             — drop a single item (Q)
    // Action.RELEASE_USE_ITEM      — release the use key (bow shot)
    // Action.SWAP_ITEM_WITH_OFFHAND — swap hands (F key)
    // Action.STAB                  — spear stab
    // Action.CHANGE_DESTROY_DIRECTION — different block face while mining (26.3 only)
}
```

#### `ServerboundPunchPacket` (26.3) / `ServerboundSwingPacket` (1.21.11, 26.2)

26.3 removed `ServerboundSwingPacket`; a left-click swing is now `ServerboundPunchPacket`, which has no fields (the server always treats it as the main hand and fires `PlayerArmSwingEvent`).

```java
// @only 26.3
import net.minecraft.network.protocol.game.ServerboundPunchPacket;

if (msg instanceof ServerboundPunchPacket) {
    // The player left-clicked (no hand field)
}
```

```java
// @only 1.21.11
import net.minecraft.network.protocol.game.ServerboundSwingPacket;

if (msg instanceof ServerboundSwingPacket swing) {
    InteractionHand hand = swing.getHand(); // Which hand was swung (same on 26.2)
}
```

---

## FriendlyByteBuf Common Operations

```java
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;

FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

// Write
buf.writeInt(42);
buf.writeUtf("hello");
buf.writeBoolean(true);
buf.writeFloat(3.14f);
buf.writeVarInt(1000);       // Compressed integer (common in packets)
buf.writeIdentifier(Identifier.withDefaultNamespace("stone"));

// Read
int i = buf.readInt();
String s = buf.readUtf(32767);  // Max length
boolean b = buf.readBoolean();
float f = buf.readFloat();
int vi = buf.readVarInt();
```

---

## Related Skills

- `Skills/nms/nms-packet-sender/SKILL.md` — Sending packets
- `Skills/nms/nms-packet-interceptor/SKILL.md` — Intercepting packets
- `Skills/_shared/nms-threading.md` — Thread safety
- `docs/paper-nms/network.md` — Netty pipeline structure
