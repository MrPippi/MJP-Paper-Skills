# examples — nms-custom-menu

## Example 1: Open a basic 3-row GUI

**Input:**
```
package_name: com.example.gui
menu_class_name: ShopMenu
menu_type: GENERIC_9x3
rows: 3
```

**Output — open the GUI from a command:**
```java
@Override
public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
    if (!(sender instanceof Player player)) return true;

    // Must be called on the main thread
    ServerPlayer nms = ((CraftPlayer) player).getHandle();
    nms.openMenu(new CustomMenuProvider("Shop"));
    return true;
}
```

---

## Example 2: Pre-fill GUI items and intercept clicks

**Input:**
```
package_name: com.example.gui
menu_class_name: ShopMenu
rows: 3
```

**Output — pre-fill items in the CustomMenu constructor and handle clicks in the listener:**
```java
// In the 3-argument CustomMenu constructor from SKILL.md, after the slots are registered:
//     menuInventory.setItem(0, createShopItem(Material.DIAMOND_SWORD, "Legendary Sword", NamedTextColor.AQUA, 1000));
//     menuInventory.setItem(1, createShopItem(Material.GOLDEN_APPLE, "Golden Apple", NamedTextColor.YELLOW, 50));

private static net.minecraft.world.item.ItemStack createShopItem(
        Material material, String name, NamedTextColor color, int price) {
    org.bukkit.inventory.ItemStack bukkit = new org.bukkit.inventory.ItemStack(material);
    ItemMeta meta = bukkit.getItemMeta();
    meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
    meta.lore(List.of(Component.text("Price: " + price + " coins", NamedTextColor.GRAY)
        .decoration(TextDecoration.ITALIC, false)));
    bukkit.setItemMeta(meta);
    return CraftItemStack.asNMSCopy(bukkit);
}
```

**Listener handles click-to-purchase:**
```java
@EventHandler
public void onInventoryClick(InventoryClickEvent event) {
    if (!(event.getView().getTopInventory().getHolder() instanceof CustomMenuHolder)) return;
    event.setCancelled(true);

    int slot = event.getRawSlot();
    if (slot == 0) purchaseItem(event.getWhoClicked(), "Legendary Sword", 1000);
    if (slot == 1) purchaseItem(event.getWhoClicked(), "Golden Apple", 50);
}
```

---

## Example 3: Countdown in the GUI title

**Input:**
```
package_name: com.example.gui
menu_class_name: TimerMenu
rows: 1
```

**Output — update the GUI title every second to show a countdown (`InventoryView#setTitle` resends the title for you; the task stops when the player closes the GUI or another one replaces it):**
```java
// Use a BukkitRunnable for periodic updates
new BukkitRunnable() {
    int remaining = 60;

    @Override
    public void run() {
        InventoryView view = player.getOpenInventory();
        if (!player.isOnline() || !(view.getTopInventory().getHolder() instanceof CustomMenuHolder)) {
            cancel();   // closed, or another GUI is open now: do not touch it
            return;
        }
        if (remaining <= 0) {
            cancel();
            player.closeInventory();
            return;
        }

        view.setTitle("Time left: " + remaining + "s");
        remaining--;
    }
}.runTaskTimer(plugin, 0L, 20L);
```
