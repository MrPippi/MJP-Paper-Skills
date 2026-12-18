# examples — nms-attribute-modifier

## Example 1: RPG equipment attack bonus

**Input:**
```
package_name: com.example.rpg
```

**Output — WeaponBonus.java, +5 attack damage while a diamond sword is held:**
```java
package com.example.rpg;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

/** The bonus is temporary (not saved), so it is computed again whenever the held item may have changed. */
public final class WeaponBonus implements Listener {

    private static final String NAMESPACE = "myplugin";
    private static final String PATH = "sword_bonus";

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent event) {
        update(event.getPlayer(), event.getPlayer().getInventory().getItem(event.getNewSlot()));
    }

    @EventHandler
    public void onSlotChange(PlayerInventorySlotChangeEvent event) {   // moved, dropped or picked up without switching slots
        if (event.getSlot() == event.getPlayer().getInventory().getHeldItemSlot()) {
            update(event.getPlayer(), event.getNewItemStack());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        update(event.getPlayer(), event.getPlayer().getInventory().getItemInMainHand());
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent event) {
        update(event.getPlayer(), event.getPlayer().getInventory().getItemInMainHand());
    }

    private static void update(Player player, ItemStack held) {
        if (held != null && held.getType() == Material.DIAMOND_SWORD) {
            AttributeUtil.addModifier(player, Attributes.ATTACK_DAMAGE, ModifierBuilder.addition(NAMESPACE, PATH, 5.0));
        } else {
            AttributeUtil.removeModifier(player, Attributes.ATTACK_DAMAGE, Identifier.fromNamespaceAndPath(NAMESPACE, PATH));
        }
    }
}
```

If the bonus belongs to one particular item, put it on the item instead (`attribute_modifiers` component, see `nms-data-component`):
vanilla then applies and removes it.

---

## Example 2: Buff/Debuff system (speed multiplier)

**Input:**
```
package_name: com.example.rpg
```

**Output — SpeedBuff.java, +50% movement speed for 10 seconds; using it again restarts the 10 seconds:**
```java
package com.example.rpg;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Main thread only. The modifier is temporary: logging out, dying or a server stop during the buff ends it instead of saving it. */
public final class SpeedBuff {

    private static final String NAMESPACE = "myplugin";
    private static final String PATH = "speed_buff";
    private static final long DURATION_TICKS = 200L;

    private final Plugin plugin;
    private final Map<UUID, BukkitTask> expiry = new HashMap<>();

    public SpeedBuff(Plugin plugin) {
        this.plugin = plugin;
    }

    public void apply(Player player) {
        UUID id = player.getUniqueId();
        AttributeUtil.addModifier(player, Attributes.MOVEMENT_SPEED, ModifierBuilder.multiplyBase(NAMESPACE, PATH, 0.5));
        BukkitTask previous = expiry.put(id, plugin.getServer().getScheduler().runTaskLater(plugin, () -> expire(id), DURATION_TICKS));
        if (previous != null) {
            previous.cancel();
        }
    }

    private void expire(UUID id) {
        expiry.remove(id);
        Player player = plugin.getServer().getPlayer(id);   // looked up again: the entity changes when the player rejoins
        if (player != null) {
            AttributeUtil.removeModifier(player, Attributes.MOVEMENT_SPEED, Identifier.fromNamespaceAndPath(NAMESPACE, PATH));
        }
    }
}
```

---

## Example 3: Dynamically set Boss health

**Input:**
```
package_name: com.example.rpg
```

**Output — set Boss max health based on difficulty:**
```java
public void spawnBoss(Location loc, int difficulty) {
    // Spawn a vanilla zombie (for a custom NMS class see the nms-custom-entity skill)
    org.bukkit.entity.Zombie zombie = (org.bukkit.entity.Zombie)
        loc.getWorld().spawnEntity(loc, org.bukkit.entity.EntityType.ZOMBIE);

    // Set base max health (50/100/200 by difficulty)
    double maxHp = 50.0 * Math.pow(2, difficulty - 1);
    AttributeUtil.setMaxHealth(zombie, maxHp);
    zombie.setHealth(maxHp);

    // Add attack damage bonus; permanent, so the boss keeps it when its chunk unloads
    AttributeUtil.addPermanentModifier(zombie, Attributes.ATTACK_DAMAGE,
        ModifierBuilder.multiplyTotal("myplugin", "boss_attack_" + difficulty,
            difficulty * 0.5)); // difficulty 1 = x1.5, difficulty 2 = x2.0
}
```

---

## Example 4: Read and display attribute values

**Input:**
```
package_name: com.example.rpg
```

**Output — command that shows all of the player's current attribute values:**
```java
player.sendMessage(Component.text("=== Attribute Panel ===", NamedTextColor.GOLD));
player.sendMessage(Component.text("Max health: ", NamedTextColor.WHITE)
    .append(Component.text(String.format("%.1f", AttributeUtil.getMaxHealth(player)), NamedTextColor.RED)));
player.sendMessage(Component.text("Attack damage: ", NamedTextColor.WHITE)
    .append(Component.text(String.format("%.2f", AttributeUtil.getAttackDamage(player)), NamedTextColor.YELLOW)));
player.sendMessage(Component.text("Movement speed: ", NamedTextColor.WHITE)
    .append(Component.text(String.format("%.4f", AttributeUtil.getMovementSpeed(player)), NamedTextColor.GREEN)));

// Show base value vs final value
double baseHp = AttributeUtil.getBaseValue(player, Attributes.MAX_HEALTH);
double finalHp = AttributeUtil.getValue(player, Attributes.MAX_HEALTH);
player.sendMessage(Component.text("(base " + baseHp + " -> final " + String.format("%.1f", finalHp) + ")", NamedTextColor.GRAY));
```
