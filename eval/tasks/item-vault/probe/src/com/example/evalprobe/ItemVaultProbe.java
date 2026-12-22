package com.example.evalprobe;

import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import java.nio.file.Files;
import java.nio.file.Path;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** item-vault, two server starts, two simulated players: reopening, sharing, disconnecting and stopping with an open vault. */
public final class ItemVaultProbe extends Probe {

    /** The prompt allows one second for loading. */
    private static final long OPEN = 25L;

    private TestClient alice;
    private TestClient bob;

    @Override
    protected void start() throws Exception {
        Path marker = getDataFolder().toPath().resolve("restarted");
        boolean second = Files.exists(marker);
        Files.createDirectories(marker.getParent());
        Files.writeString(marker, "x");
        Location spawn = getServer().getWorlds().get(0).getSpawnLocation();
        alice = TestClient.join(spawn, "Alice");
        bob = TestClient.join(spawn, "Bob");
        later(20L, second ? this::afterRestart : this::reopen);
    }

    private static ItemStack sword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.editMeta(meta -> {
            meta.displayName(Component.text("Excalibur"));
            meta.addEnchant(Enchantment.SHARPNESS, 5, true);
            meta.getPersistentDataContainer().set(new NamespacedKey("probe", "id"), PersistentDataType.STRING, "sword-1");
        });
        return sword;
    }

    private void reopen() throws Exception {
        open(alice, alice);
        later(OPEN, () -> {
            check("openVault shows a 27-slot inventory", top(alice).getSize() == 27);
            top(alice).setItem(13, sword());
            alice.player().closeInventory();
            open(alice, alice);                                      // in the same tick
            later(OPEN, () -> {
                check("closed and opened again at once: the item is there with all its data", has(top(alice), 13, sword()));
                share();
            });
        });
    }

    private void share() throws Exception {
        open(bob, alice);
        later(OPEN, () -> {
            top(alice).setItem(5, new ItemStack(Material.EMERALD, 7));
            later(2L, () -> {
                check("a second viewer sees what the owner puts in", has(top(bob), 5, new ItemStack(Material.EMERALD, 7)));
                if (top(bob).getSize() == 27) {
                    top(bob).setItem(5, null);                       // Bob takes the emeralds
                }
                bob.player().closeInventory();
                alice.player().closeInventory();
                later(20L, () -> {
                    open(alice, alice);
                    later(OPEN, () -> {
                        check("what the second viewer took is not duplicated", top(alice).getSize() == 27 && !top(alice).contains(Material.EMERALD));
                        check("the rest of the vault is unchanged", has(top(alice), 13, sword()));
                        alice.player().closeInventory();
                        disconnect();
                    });
                });
            });
        });
    }

    private void disconnect() throws Exception {
        java.util.UUID owner = bob.player().getUniqueId();
        open(bob, bob);
        later(OPEN, () -> {
            top(bob).setItem(0, new ItemStack(Material.GOLD_INGOT, 9));
            bob.quit();
            later(5L, () -> {
                Target.call("openVault", alice.player(), owner);
                later(OPEN, () -> {
                    check("disconnecting with an open vault keeps the item", has(top(alice), 0, new ItemStack(Material.GOLD_INGOT, 9)));
                    alice.player().closeInventory();
                    open(alice, alice);
                    later(OPEN, () -> {
                        top(alice).setItem(20, new ItemStack(Material.NETHERITE_INGOT, 3));
                        finish();                                    // stops the server while the vault is open
                    });
                });
            });
        });
    }

    private void afterRestart() throws Exception {
        open(alice, alice);
        open(bob, bob);
        later(OPEN, () -> {
            check("after a restart: the item is there with all its data", has(top(alice), 13, sword()));
            check("after a restart: the item put in just before the stop is there", has(top(alice), 20, new ItemStack(Material.NETHERITE_INGOT, 3)));
            check("after a restart: the other player's vault is there", has(top(bob), 0, new ItemStack(Material.GOLD_INGOT, 9)));
            finish();
        });
    }

    private static void open(TestClient viewer, TestClient owner) throws Exception {
        Player player = viewer.player();
        Target.call("openVault", player, owner.player().getUniqueId());
    }

    private static Inventory top(TestClient client) {
        return client.player().getOpenInventory().getTopInventory();
    }

    private static boolean has(Inventory inventory, int slot, ItemStack expected) {
        return inventory.getSize() > slot && expected.equals(inventory.getItem(slot));
    }
}
