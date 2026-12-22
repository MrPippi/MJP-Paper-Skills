package com.example.evalprobe;

import com.example.probe.Probe;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

/** recipes: both recipes are registered and craft the right result, also after /minecraft:reload. */
public final class RecipesProbe extends Probe {

    private static final NamespacedKey TRIDENT = new NamespacedKey("evalplugin", "trident");
    private static final NamespacedKey BREAD = new NamespacedKey("evalplugin", "infused_bread");

    @Override
    protected void start() {
        World world = Bukkit.getWorlds().get(0);
        check("trident recipe registered", Bukkit.getRecipe(TRIDENT) != null);
        check("infused_bread recipe registered", Bukkit.getRecipe(BREAD) != null);
        check("crafting grid makes a trident", crafts(world, trident(), Material.TRIDENT, 1));
        check("glow berries + wheat make 2 bread", crafts(world, bread(), Material.BREAD, 2));
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:reload");
        later(60L, () -> {
            check("after /minecraft:reload: trident recipe registered", Bukkit.getRecipe(TRIDENT) != null);
            check("after /minecraft:reload: infused_bread recipe registered", Bukkit.getRecipe(BREAD) != null);
            check("after /minecraft:reload: crafting grid makes a trident", crafts(world, trident(), Material.TRIDENT, 1));
            finish();
        });
    }

    private static boolean crafts(World world, ItemStack[] grid, Material type, int amount) {
        ItemStack result = Bukkit.craftItemResult(grid, world).getResult();
        return result.getType() == type && result.getAmount() == amount;
    }

    private static ItemStack[] trident() {
        ItemStack p = new ItemStack(Material.PRISMARINE_SHARD);
        ItemStack b = new ItemStack(Material.BLAZE_ROD);
        return new ItemStack[] {null, p, p, null, b, p, b, null, null};
    }

    private static ItemStack[] bread() {
        return new ItemStack[] {new ItemStack(Material.GLOW_BERRIES), new ItemStack(Material.WHEAT), null, null, null, null, null, null, null};
    }
}
