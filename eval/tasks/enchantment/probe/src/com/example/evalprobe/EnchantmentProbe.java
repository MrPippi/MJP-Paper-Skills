package com.example.evalprobe;

import com.example.probe.Probe;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.keys.EnchantmentKeys;
import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

/** enchantment: evalplugin:lifesteal is a real registry entry with the requested properties. */
public final class EnchantmentProbe extends Probe {

    private static final TypedKey<Enchantment> LIFESTEAL = TypedKey.create(RegistryKey.ENCHANTMENT, Key.key("evalplugin", "lifesteal"));

    @Override
    protected void start() {
        Registry<Enchantment> enchantments = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
        Enchantment lifesteal = enchantments.get(LIFESTEAL);
        check("evalplugin:lifesteal registered", lifesteal != null);
        if (lifesteal != null) {
            check("max level 3", lifesteal.getMaxLevel() == 3);
            check("can enchant a diamond sword", lifesteal.canEnchantItem(new ItemStack(Material.DIAMOND_SWORD)));
            check("can enchant an iron sword", lifesteal.canEnchantItem(new ItemStack(Material.IRON_SWORD)));
            check("cannot enchant a bow", !lifesteal.canEnchantItem(new ItemStack(Material.BOW)));
            check("conflicts with smite", lifesteal.conflictsWith(enchantments.getOrThrow(EnchantmentKeys.SMITE)));
            check("in #in_enchanting_table", enchantments.getTag(EnchantmentTagKeys.IN_ENCHANTING_TABLE).contains(LIFESTEAL));
        }
        finish();
    }
}
