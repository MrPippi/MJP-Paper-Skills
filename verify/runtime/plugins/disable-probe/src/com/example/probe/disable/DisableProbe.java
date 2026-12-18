package com.example.probe.disable;

import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import com.example.shop.ShopPlugin;
import com.example.shop.gui.EscrowMenu;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.List;

/**
 * What the paper-chest-gui and paper-display-entities templates leave behind when their plugin is disabled.
 * During onDisable the plugin's own listeners and schedulers no longer run, so cleanup that relies on them does nothing.
 */
public final class DisableProbe extends Probe {

    @Override
    protected void start() {
        Location spawn = getServer().getWorlds().get(0).getSpawnLocation();
        spawn.getWorld().addPluginChunkTicket(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4, this);
        TestClient client = TestClient.join(spawn, "EscrowTester");
        later(20L, () -> {
            escrowMenu(client.player());
            holograms(spawn.getChunk());
            client.quit();
            finish();
        });
    }

    private void escrowMenu(Player player) {
        ShopPlugin shop = (ShopPlugin) getServer().getPluginManager().getPlugin("ShopGui");
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);

        player.openInventory(new EscrowMenu(player, List.of(sword)).getInventory());
        player.closeInventory();
        check("escrow menu returns its item when the player closes it", count(player, Material.DIAMOND_SWORD) == 1);

        player.getInventory().clear();
        EscrowMenu menu = new EscrowMenu(player, List.of(sword));
        player.openInventory(menu.getInventory());
        check("escrow menu is open before the plugin is disabled", shop.menus().isOpen(player, menu));
        getServer().getPluginManager().disablePlugin(shop);
        check("plugin disable closes the menu", player.getOpenInventory().getTopInventory().getHolder() != menu);
        check("plugin disable returns the escrowed item exactly once", count(player, Material.DIAMOND_SWORD) == 1);
    }

    private void holograms(Chunk chunk) {
        Plugin holograms = getServer().getPluginManager().getPlugin("Holograms");
        NamespacedKey key = new NamespacedKey(holograms, "hologram");
        check("hologram plugin spawned its hologram", tagged(chunk, key) == 1);
        getServer().getPluginManager().disablePlugin(holograms);
        check("plugin disable removes the hologram", tagged(chunk, key) == 0);
    }

    private static int count(Player player, Material material) {
        return Arrays.stream(player.getInventory().getContents())
                .filter(stack -> stack != null && stack.getType() == material).mapToInt(ItemStack::getAmount).sum();
    }

    private static long tagged(Chunk chunk, NamespacedKey key) {
        return Arrays.stream(chunk.getEntities())
                .filter(e -> e instanceof TextDisplay && e.getPersistentDataContainer().has(key, PersistentDataType.STRING)).count();
    }
}
