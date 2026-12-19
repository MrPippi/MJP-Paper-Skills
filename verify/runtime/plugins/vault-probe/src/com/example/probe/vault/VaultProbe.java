package com.example.probe.vault;

import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import com.example.vault.VaultMenu;
import com.example.vault.VaultService;
import com.example.vault.backpack.Backpacks;
import com.example.vault.store.ItemCodec;
import com.example.vault.store.ItemDataException;
import com.example.vault.store.SqliteVaultStore;
import com.example.vault.store.StoredItems;
import com.example.vault.store.VaultSaver;
import com.example.vault.store.VaultStore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.ShulkerBox;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * paper-item-storage (template and example classes in this jar): round trips, bytes of an older server, damaged and newer
 * data, and the vault itself with two simulated players. The second start reads what the first one saved while closing.
 */
public final class VaultProbe extends Probe {

    private static final UUID SHARED = new UUID(0, 1);
    private static final UUID DAMAGED = new UUID(0, 2);
    private static final UUID NEWER = new UUID(0, 3);

    /** Base64 of {@code ItemCodec.encode(sample()).data()} on Paper 1.21.11. */
    private static final String FROM_1_21_11 = 
            "AQAAAAYAAAAAAAAAwh+LCAAAAAAAAP9tj7FOAzEQBR9cIozpgoCvoKBNEymCnipttGcvxIq9e7LXIp/PheYa6tFoNB4Y8PBORgeuLakAm53DbY"
            + "p4KUk4VPqybUxUVOKx/WiNA9ZBuxiAGw8ftEwqLNY8nheFJZxIrFzBgMcFtBPVSbi12V/D42lBoTfTchQq7K6RrBWrb83RYWV8Mdx/XALlNPb6"
            + "rxjnDY/NZx9zCvt+Pic7UO7cHNxUdeTtvHX3N/H6NufxC3dMqej+AAAAAAAAAAAAAIkfiwgAAAAAAAD/TY0xDsIwEAQXHCQwVUB8hoaGN9Ciwz"
            + "mEhX0X2Rcpz08iilBsMdLOrgccjncyenCpUQU43fbYxg6XHIVDobdd62dIXy7Pl44Ou6CDGICNhw+aexUWqwecVyGoGM1U/NJzaGrSRXEeTTTO"
            + "v4d2FThzodT9rbdzMAH2BHq3nwAAAAAAAEwfiwgAAAAAAAD/42JgYGbgdkksSQxLLSrOzM9jYBCy52Bgykxh4M/NzEtNLkpMK7FKKkpNTGFmYE"
            + "3OL80rYWBgcGAAAF2F3jw4AAAAAAAAAA==";

    private static final int DATA_VERSION_1_21_11 = 4671;

    private Path file;
    private SqliteVaultStore sqlite;
    private FlakyStore store;
    private VaultService vaults;
    private TestClient alice;
    private TestClient bob;

    /** The real store with writes that can be made to fail. */
    private static final class FlakyStore implements VaultStore {
        private final VaultStore delegate;
        private volatile boolean failing;

        private FlakyStore(VaultStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public Optional<StoredItems> load(UUID id) {
            return delegate.load(id);
        }

        @Override
        public void save(UUID id, StoredItems items) {
            if (failing) {
                throw new IllegalStateException("simulated disk error");
            }
            delegate.save(id, items);
        }

        @Override
        public void close() {
            delegate.close();
        }
    }

    @Override
    protected void start() throws Exception {
        file = getDataFolder().toPath().resolve("vaults.db");
        boolean second = Files.exists(file);
        sqlite = new SqliteVaultStore(file);
        store = new FlakyStore(sqlite);
        vaults = new VaultService(this, new VaultSaver(store, getSLF4JLogger()), 27, Component.text("Vault"), item -> !Backpacks.isBackpack(this, item));
        getServer().getPluginManager().registerEvents(vaults, this);
        alice = TestClient.join(getServer().getWorlds().get(0).getSpawnLocation(), "Alice");
        if (second) {
            later(5L, this::afterRestart);
            return;
        }
        bob = TestClient.join(getServer().getWorlds().get(0).getSpawnLocation(), "Bob");
        codec();
        later(5L, this::closeAndReopen);
    }

    private ItemStack[] sample() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.editMeta(meta -> {
            meta.displayName(Component.text("Excalibur", NamedTextColor.GOLD));
            meta.addEnchant(Enchantment.SHARPNESS, 5, true);
            meta.getPersistentDataContainer().set(new NamespacedKey("probe", "id"), PersistentDataType.STRING, "sword-1");
        });
        ItemStack box = new ItemStack(Material.SHULKER_BOX);
        box.editMeta(BlockStateMeta.class, meta -> {
            ShulkerBox state = (ShulkerBox) meta.getBlockState();
            state.getInventory().setItem(3, new ItemStack(Material.EMERALD, 17));
            meta.setBlockState(state);
        });
        return new ItemStack[]{null, sword, ItemStack.empty(), box, new ItemStack(Material.BREAD, 64), null};
    }

    private void codec() throws Exception {
        ItemStack[] items = sample();
        StoredItems stored = ItemCodec.encode(items);
        ItemStack[] back = ItemCodec.decode(stored);
        check("round trip keeps slots, amounts and all item data", same(items, back));
        check("empty slots come back as empty stacks, not null", back[0] != null && back[0].isEmpty() && back[5].isEmpty());
        ItemStack[] old = ItemCodec.decode(new StoredItems(Base64.getDecoder().decode(FROM_1_21_11), DATA_VERSION_1_21_11));
        check("bytes written by 1.21.11 are read", same(items, old));

        byte[] cut = Arrays.copyOf(stored.data(), stored.data().length / 2);
        check("damaged bytes are reported, not read as empty", fails(new StoredItems(cut, stored.dataVersion())));
        check("a newer data version is refused", fails(new StoredItems(stored.data(), stored.dataVersion() + 1)));
        String direct;
        try {
            direct = "read as " + ItemStack.deserializeBytes(futureItem()).getType();
        } catch (RuntimeException e) {
            direct = e.toString();
        }
        log("deserializeBytes with a newer data version -> " + direct);
        sqlite.save(DAMAGED, new StoredItems(cut, stored.dataVersion()));
        sqlite.save(NEWER, new StoredItems(stored.data(), stored.dataVersion() + 1));
    }

    private byte[] futureItem() throws Exception {
        CompoundTag tag = NbtIo.readCompressed(new ByteArrayInputStream(new ItemStack(Material.STONE).serializeAsBytes()), NbtAccounter.unlimitedHeap());
        tag.putInt("DataVersion", tag.getIntOr("DataVersion", 0) + 1000);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        return out.toByteArray();
    }

    private boolean fails(StoredItems stored) {
        try {
            ItemCodec.decode(stored);
            return false;
        } catch (ItemDataException e) {
            return true;
        }
    }

    private void closeAndReopen() {
        Player player = alice.player();
        UUID id = player.getUniqueId();
        vaults.open(player, id);
        vaults.open(player, id);                                     // impatient player
        later(5L, () -> {
            VaultMenu menu = menuOf(player);
            check("the vault opens", menu != null && menu.getInventory().getSize() == 27);
            menu.getInventory().setItem(13, new ItemStack(Material.DIAMOND, 5));
            player.closeInventory();
            vaults.open(player, id);                                 // at once: the write is still queued
            later(5L, () -> {
                VaultMenu again = menuOf(player);
                check("reopening at once shows the saved item in its slot", again != null && again != menu && has(again, 13, Material.DIAMOND, 5));
                vaults.open(player, id);
                check("the command while it is open changes nothing", menuOf(player) == again);
                player.closeInventory();
                shared();
            });
        });
    }

    private void shared() {
        vaults.open(alice.player(), SHARED);
        vaults.open(bob.player(), SHARED);
        later(5L, () -> {
            VaultMenu menu = menuOf(alice.player());
            check("two viewers share one inventory", menu != null && menu == menuOf(bob.player()));
            menu.getInventory().setItem(0, new ItemStack(Material.GOLD_INGOT, 3));
            alice.player().closeInventory();
            menu.getInventory().setItem(1, new ItemStack(Material.IRON_INGOT, 4));
            bob.player().closeInventory();
            vaults.open(alice.player(), SHARED);
            later(5L, () -> {
                VaultMenu again = menuOf(alice.player());
                check("changes after the first viewer left are saved too", again != null && again != menu
                        && has(again, 0, Material.GOLD_INGOT, 3) && has(again, 1, Material.IRON_INGOT, 4));
                alice.player().closeInventory();
                damaged();
            });
        });
    }

    private void damaged() {
        byte[] before = sqlite.load(DAMAGED).orElseThrow().data();
        vaults.open(alice.player(), DAMAGED);
        vaults.open(bob.player(), NEWER);
        later(5L, () -> {
            check("a damaged vault and a newer vault stay closed, the players are told", menuOf(alice.player()) == null && menuOf(bob.player()) == null
                    && alice.messages("cannot be opened") == 1 && bob.messages("cannot be opened") == 1);
            check("the damaged bytes are untouched", Arrays.equals(before, sqlite.load(DAMAGED).orElseThrow().data()));
            writeFailure();
        });
    }

    private void writeFailure() {
        Player player = bob.player();
        UUID id = player.getUniqueId();
        store.failing = true;
        vaults.open(player, id);
        later(5L, () -> {
            menuOf(player).getInventory().setItem(2, new ItemStack(Material.BREAD, 7));
            player.closeInventory();
            later(5L, () -> {
                check("the write failed", sqlite.load(id).isEmpty());
                vaults.open(player, id);
                later(5L, () -> {
                    check("the items are kept in memory after a failed write", has(menuOf(player), 2, Material.BREAD, 7));
                    player.closeInventory();
                    store.failing = false;
                    vaults.saveOpen();
                    later(5L, () -> {
                        check("the next retry writes them", has(ItemCodec.decode(sqlite.load(id).orElseThrow()), 2, Material.BREAD, 7));
                        backpack();
                    });
                });
            });
        });
    }

    private void backpack() {
        Player player = bob.player();
        Backpacks backpacks = new Backpacks(this, vaults);
        ItemStack bag = backpacks.create();
        ItemStack other = backpacks.create();
        check("backpacks do not stack and have different ids", bag.getMaxStackSize() == 1 && !bag.isSimilar(other));
        player.getInventory().clear();
        backpacks.open(player, bag);
        later(5L, () -> {
            VaultMenu menu = menuOf(player);
            menu.getInventory().setItem(0, bag);
            menu.getInventory().setItem(1, new ItemStack(Material.APPLE));
            player.closeInventory();
            check("a forbidden item is handed back when closing", player.getInventory().contains(bag) && menu.getInventory().getItem(0) == null);
            backpacks.open(player, bag.clone());
            later(5L, () -> {
                check("a copy of the backpack opens the same contents", has(menuOf(player), 1, Material.APPLE, 1));
                player.closeInventory();
                shutdown();
            });
        });
    }

    /** Like onDisable with an open vault. */
    private void shutdown() {
        Player player = alice.player();
        vaults.open(player, player.getUniqueId());
        later(5L, () -> {
            ItemStack bag = new Backpacks(this, vaults).create();
            menuOf(player).getInventory().setItem(20, new ItemStack(Material.NETHERITE_INGOT, 2));
            menuOf(player).getInventory().setItem(21, bag);
            vaults.close(10);
            check("closing the service hands back forbidden items", player.getInventory().contains(bag));
            check("closing the service closes the window", menuOf(player) == null);
            finish();
        });
    }

    private void afterRestart() {
        Player player = alice.player();
        vaults.open(player, player.getUniqueId());
        later(5L, () -> {
            VaultMenu menu = menuOf(player);
            check("restart: items from before and from the open window are there",
                    has(menu, 13, Material.DIAMOND, 5) && has(menu, 20, Material.NETHERITE_INGOT, 2));
            vaults.close(10);
            finish();
        });
    }

    private static VaultMenu menuOf(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder() instanceof VaultMenu menu ? menu : null;
    }

    private static boolean has(VaultMenu menu, int slot, Material type, int amount) {
        return menu != null && has(menu.getInventory().getContents(), slot, type, amount);
    }

    private static boolean has(ItemStack[] items, int slot, Material type, int amount) {
        return items[slot] != null && items[slot].getType() == type && items[slot].getAmount() == amount;
    }

    private static boolean same(ItemStack[] expected, ItemStack[] actual) {
        if (expected.length != actual.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            ItemStack want = expected[i] == null ? ItemStack.empty() : expected[i];
            if (!want.equals(actual[i])) {
                return false;
            }
        }
        return true;
    }
}
