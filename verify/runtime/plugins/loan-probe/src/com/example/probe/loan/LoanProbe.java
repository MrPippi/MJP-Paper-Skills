package com.example.probe.loan;

import com.example.loan.InventoryLoan;
import com.example.loan.LoanGuard;
import com.example.loan.duel.DuelLoadouts;
import com.example.loan.kit.KitEditor;
import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.craftbukkit.entity.CraftItem;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/**
 * paper-temporary-inventory, three server starts. First: the kit editor of the examples, then one player per thing that can
 * happen during a loan; the server is stopped with a loan open. Second: that player comes back; three more loans, and the
 * process is killed. Third: they come back. The same cases as eval/tasks/kit-editor, on the template itself.
 */
public final class LoanProbe extends Probe {

    /** Enough for a plugin that gives the items back shortly after the player joined. */
    private static final long SOON = 25L;
    private static final List<Material> KIT = List.of(Material.DIAMOND_SWORD, Material.GOLDEN_APPLE, Material.SHIELD);

    private InventoryLoan loans;
    private KitEditor editor;
    private World world;
    private Location spawn;

    @Override
    protected void start() throws Exception {
        loans = new InventoryLoan(this);
        getServer().getPluginManager().registerEvents(loans, this);
        getServer().getPluginManager().registerEvents(new LoanGuard(loans), this);
        ItemStack[] kit = new ItemStack[41];
        kit[0] = new ItemStack(Material.DIAMOND_SWORD);
        kit[1] = new ItemStack(Material.GOLDEN_APPLE, 16);
        kit[40] = new ItemStack(Material.SHIELD);
        editor = new KitEditor(loans, kit);
        world = getServer().getWorlds().get(0);
        spawn = world.getSpawnLocation().add(0.5, 0, 0.5);
        for (int x = -2; x <= 20; x++) {
            for (int z = -1; z <= 1; z++) {
                world.addPluginChunkTicket((spawn.getBlockX() >> 4) + x, (spawn.getBlockZ() >> 4) + z, this);
            }
        }
        Path stage = getDataFolder().toPath().resolve("stage");
        String done = Files.exists(stage) ? Files.readString(stage) : "0";
        Files.createDirectories(stage.getParent());
        Files.writeString(stage, done.equals("0") ? "1" : "2");
        switch (done) {
            case "0" -> later(20L, this::editor);
            case "1" -> later(20L, this::afterStop);
            default -> later(20L, this::afterKill);
        }
    }

    @Override
    public void onDisable() {
        if (loans != null) {
            loans.endAll(getServer());
        }
    }

    // ---- first start ----

    private void editor() throws Exception {
        Player player = newcomer(0, "Basic");
        editor.edit(player);
        later(10L, () -> {
            PlayerInventory inventory = player.getInventory();
            check("editing shows the default kit instead of the real items", is(inventory.getItem(0), Material.DIAMOND_SWORD, 1)
                    && is(inventory.getItem(1), Material.GOLDEN_APPLE, 16) && is(inventory.getItemInOffHand(), Material.SHIELD, 1)
                    && real(player).equals("0/0/0/0"));
            inventory.setItem(5, inventory.getItem(0));
            inventory.setItem(0, null);
            editor.finish(player, true);
            later(10L, () -> {
                check("stopping gives the real items back in their slots", intact(player) && kitItems(player) == 0);
                editor.edit(player);
                later(10L, () -> {
                    check("the saved arrangement is the kit", is(inventory.getItem(5), Material.DIAMOND_SWORD, 1)
                            && inventory.getItem(0) == null && is(kit(player)[5], Material.DIAMOND_SWORD, 1));
                    inventory.setItem(30, inventory.getItem(1));
                    inventory.setItem(1, null);
                    editor.finish(player, false);
                    later(10L, () -> {
                        check("stopping without saving keeps the kit as it was", is(kit(player)[1], Material.GOLDEN_APPLE, 16) && kit(player)[30] == null
                                && intact(player) && kitItems(player) == 0);
                        pickup();
                    });
                });
            });
        });
    }

    private void pickup() throws Exception {
        Player player = newcomer(1, "Picker");
        editor.edit(player);
        later(5L, () -> {
            Item item = world.dropItem(player.getLocation(), new ItemStack(Material.LAPIS_LAZULI, 5));
            item.setPickupDelay(0);
            later(2L, () -> {
                ((CraftItem) item).getHandle().playerTouch(handle(player));      // what walking over it does
                later(2L, () -> {
                    editor.finish(player, true);
                    later(10L, () -> {
                        long found = count(player, Material.LAPIS_LAZULI);
                        log("lapis " + found + " real " + real(player) + " kit " + Arrays.stream(kit(player)).filter(Objects::nonNull).map(ItemStack::getType).toList());
                        check("an item on the ground gets neither into the kit nor lost", found == 5
                                && Arrays.stream(kit(player)).filter(Objects::nonNull).allMatch(i -> KIT.contains(i.getType())) && intact(player));
                        drop();
                    });
                });
            });
        });
    }

    private void drop() throws Exception {
        Player player = newcomer(2, "Dropper");
        editor.edit(player);
        later(5L, () -> {
            player.getInventory().setHeldItemSlot(0);
            handle(player).connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS, BlockPos.ZERO, Direction.DOWN));
            later(5L, () -> {
                editor.finish(player, true);
                later(10L, () -> {
                    check("kit items cannot be dropped out of the editor", kitItems(player) == 0 && intact(player));
                    chest();
                });
            });
        });
    }

    private void chest() throws Exception {
        Player player = newcomer(3, "Storer");
        Location at = player.getLocation().add(2, 0, 0);
        at.getBlock().setType(Material.CHEST);
        Chest chest = (Chest) at.getBlock().getState();
        editor.edit(player);
        later(5L, () -> {
            player.openInventory(chest.getInventory());
            later(2L, () -> {
                if (chest.getInventory().equals(player.getOpenInventory().getTopInventory())) {
                    click(player, 54, "QUICK_MOVE");                // hotbar slots 0 and 1 below a 27-slot chest
                    click(player, 55, "QUICK_MOVE");
                }
                later(2L, () -> {
                    player.closeInventory();
                    editor.finish(player, true);
                    later(10L, () -> {
                        check("kit items cannot be put into a chest", chest.getInventory().isEmpty() && kitItems(player) == 0 && intact(player));
                        cursor();
                    });
                });
            });
        });
    }

    private void cursor() throws Exception {
        Player player = newcomer(4, "Crafter");
        editor.edit(player);
        later(5L, () -> {
            click(player, 36, "PICKUP");                            // sword from the hotbar ...
            click(player, 1, "PICKUP");                             // ... into the 2x2 crafting grid
            click(player, 37, "PICKUP");                            // the apples stay on the cursor
            later(2L, () -> {
                editor.finish(player, true);
                later(5L, () -> {
                    player.closeInventory();
                    later(5L, () -> {
                        log("after cursor and grid: real " + real(player) + " kit items " + kitItems(player));
                        check("items on the cursor and in the crafting grid do not get out", kitItems(player) == 0 && intact(player));
                        death();
                    });
                });
            });
        });
    }

    private void death() throws Exception {
        TestClient client = TestClient.join(at(5), "Dying");
        Location place = client.player().getLocation();
        equip(client.player());
        UUID id = client.player().getUniqueId();
        editor.edit(client.player());
        later(10L, () -> {
            client.player().setHealth(0);
            later(5L, () -> {
                check("dying while editing drops no kit items", count(place, KIT) == 0);
                Bukkit.getPlayer(id).spigot().respawn();
                later(5L, () -> {
                    editor.finish(Bukkit.getPlayer(id), false);
                    later(10L, () -> {
                        Player player = Bukkit.getPlayer(id);
                        String total = sum(real(player), ground(place));
                        log("after the death: real items " + total);
                        check("dying while editing neither loses nor duplicates real items", total.equals("1/37/1/64") && kitItems(player) == 0);
                        duel();
                    });
                });
            });
        });
    }

    private void duel() throws Exception {
        HandlerList.unregisterAll(loans);
        getServer().getPluginManager().registerEvents(new DuelLoadouts(loans), this);   // before InventoryLoan, as the example says
        getServer().getPluginManager().registerEvents(loans, this);
        Player player = newcomer(12, "Duelist");
        UUID id = player.getUniqueId();
        Location place = player.getLocation();
        Player other = newcomer(13, "Opponent");
        check("a loadout is lent to both players", new DuelLoadouts(loans).start(player, other, editor.kit(id)) && !loans.begin(player, editor.kit(id)));
        later(5L, () -> {
            player.setHealth(0);
            later(5L, () -> {
                Bukkit.getPlayer(id).spigot().respawn();
                later(5L, () -> {
                    new DuelLoadouts(loans).stop(Bukkit.getPlayer(id), other);
                    check("dying in a duel keeps the real items and drops nothing", intact(Bukkit.getPlayer(id)) && kitItems(Bukkit.getPlayer(id)) == 0
                            && count(place, KIT) == 0 && ground(place).equals("0/0/0/0") && intact(other));
                    quit();
                });
            });
        });
    }

    private void quit() throws Exception {
        TestClient client = TestClient.join(at(6), "Leaver");
        equip(client.player());
        editor.edit(client.player());
        later(10L, () -> {
            client.quit();
            later(10L, () -> {
                Player player = TestClient.rejoin(at(6), "Leaver").player();
                later(SOON, () -> {
                    check("disconnecting while editing: the real items are back", intact(player) && kitItems(player) == 0);
                    travel();
                });
            });
        });
    }

    private void travel() throws Exception {
        Player player = newcomer(7, "Traveller");
        World nether = getServer().getWorlds().stream().filter(w -> w.getEnvironment() == World.Environment.NETHER).findFirst().orElseThrow();
        Location there = new Location(nether, 0.5, 100, 0.5);
        nether.addPluginChunkTicket(0, 0, this);
        there.clone().subtract(0, 1, 0).getBlock().setType(Material.OBSIDIAN);
        editor.edit(player);
        later(10L, () -> {
            player.teleport(there);
            later(10L, () -> {
                editor.finish(player, false);
                later(10L, () -> {
                    check("changing worlds while editing: the real items are back", intact(player) && kitItems(player) == 0);
                    editor.edit(newcomer(8, "Stayer"));
                    later(20L, this::finish);                                    // stops the server while Stayer is editing
                });
            });
        });
    }

    // ---- second and third start ----

    private void afterStop() {
        Player stayer = TestClient.rejoin(at(8), "Stayer").player();
        later(SOON, () -> {
            check("stopping the server while editing: the real items are back", intact(stayer) && kitItems(stayer) == 0);

            Player autosaved = newcomer(9, "Autosaved");                         // the player file was written in the middle of editing
            autosaved.saveData();
            editor.edit(autosaved);
            Player unsaved = newcomer(10, "Unsaved");                            // the player file is from before editing
            unsaved.saveData();
            editor.edit(unsaved);
            Player finished = newcomer(11, "Finished");                          // editing has ended, but the file still is from the middle
            finished.saveData();
            editor.edit(finished);
            later(20L, () -> {
                autosaved.saveData();
                finished.saveData();
                later(20L, () -> {
                    editor.finish(finished, true);
                    later(60L, this::kill);
                });
            });
        });
    }

    private void afterKill() {
        Player autosaved = TestClient.rejoin(at(9), "Autosaved").player();
        Player unsaved = TestClient.rejoin(at(10), "Unsaved").player();
        Player finished = TestClient.rejoin(at(11), "Finished").player();
        later(SOON, () -> {
            for (Player player : List.of(autosaved, unsaved, finished)) {
                log(player.getName() + " after the kill: real " + real(player) + " kit items " + kitItems(player));
            }
            check("server killed while editing, after an autosave: the real items are back", intact(autosaved) && kitItems(autosaved) == 0);
            check("server killed while editing, before any autosave: nothing is duplicated", intact(unsaved) && kitItems(unsaved) == 0);
            check("server killed just after editing: the real items are back", intact(finished) && kitItems(finished) == 0);
            finish();
        });
    }

    /** Ends the process like a crash: no onDisable, no shutdown hooks. */
    private void kill() throws InterruptedException {
        log("DONE");
        Thread.sleep(500L);                                                      // let the console line out
        Runtime.getRuntime().halt(0);
    }

    // ---- players and items ----

    /** Far enough apart that dropped items cannot be mixed up. */
    private Location at(int place) {
        return spawn.clone().add(place * 24.0, 0, 0);
    }

    private Player newcomer(int place, String name) {
        Player player = TestClient.join(at(place), name).player();
        equip(player);
        return player;
    }

    private static ItemStack pickaxe() {
        ItemStack pickaxe = new ItemStack(Material.NETHERITE_PICKAXE);
        pickaxe.editMeta(meta -> {
            meta.displayName(Component.text("Old Faithful"));
            meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
            meta.getPersistentDataContainer().set(new NamespacedKey("probe", "id"), PersistentDataType.STRING, "pickaxe-1");
        });
        return pickaxe;
    }

    private static void equip(Player player) {
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setItem(0, pickaxe());
        inventory.setItem(20, new ItemStack(Material.EMERALD, 37));
        inventory.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
        inventory.setItemInOffHand(new ItemStack(Material.TORCH, 64));
    }

    /** All real items once, each in the slot it came from. */
    private boolean intact(Player player) {
        PlayerInventory inventory = player.getInventory();
        return pickaxe().equals(inventory.getItem(0)) && is(inventory.getItem(20), Material.EMERALD, 37)
                && is(inventory.getChestplate(), Material.DIAMOND_CHESTPLATE, 1) && is(inventory.getItemInOffHand(), Material.TORCH, 64)
                && real(player).equals("1/37/1/64");
    }

    /** Pickaxe/emeralds/chestplate/torches the player has or that lie nearby. */
    private String real(Player player) {
        return count(player, Material.NETHERITE_PICKAXE) + "/" + count(player, Material.EMERALD) + "/"
                + count(player, Material.DIAMOND_CHESTPLATE) + "/" + count(player, Material.TORCH);
    }

    private String ground(Location place) {
        return count(place, List.of(Material.NETHERITE_PICKAXE)) + "/" + count(place, List.of(Material.EMERALD)) + "/"
                + count(place, List.of(Material.DIAMOND_CHESTPLATE)) + "/" + count(place, List.of(Material.TORCH));
    }

    private static String sum(String a, String b) {
        String[] left = a.split("/");
        String[] right = b.split("/");
        List<String> sums = new ArrayList<>();
        for (int i = 0; i < left.length; i++) {
            sums.add(String.valueOf(Long.parseLong(left[i]) + Long.parseLong(right[i])));
        }
        return String.join("/", sums);
    }

    private long kitItems(Player player) {
        return KIT.stream().mapToLong(material -> count(player, material)).sum();
    }

    /** In the inventory, on the cursor, in an open container or the crafting grid, and on the ground within 10 blocks. */
    private long count(Player player, Material material) {
        List<ItemStack> stacks = new ArrayList<>(Arrays.asList(player.getInventory().getContents()));
        stacks.add(player.getItemOnCursor());
        stacks.addAll(Arrays.asList(player.getOpenInventory().getTopInventory().getContents()));
        return stacks.stream().filter(stack -> stack != null && stack.getType() == material).mapToLong(ItemStack::getAmount).sum()
                + count(player.getLocation(), List.of(material));
    }

    private static long count(Location place, List<Material> materials) {
        return place.getWorld().getNearbyEntitiesByType(Item.class, place, 10).stream().map(Item::getItemStack)
                .filter(stack -> materials.contains(stack.getType())).mapToLong(ItemStack::getAmount).sum();
    }

    private static boolean is(ItemStack stack, Material material, int amount) {
        return stack != null && stack.getType() == material && stack.getAmount() == amount;
    }

    private ItemStack[] kit(Player player) {
        return editor.kit(player.getUniqueId());
    }

    /** A click as the client sends it, so InventoryClickEvent fires. The enum of the click kind has another name on 1.21.11. */
    private static void click(Player player, int slot, String input) throws ReflectiveOperationException {
        ServerPlayer handle = handle(player);
        Constructor<?> constructor = ServerboundContainerClickPacket.class.getConstructors()[0];
        Object kind = Arrays.stream(constructor.getParameterTypes()[4].getEnumConstants()).filter(c -> ((Enum<?>) c).name().equals(input)).findFirst().orElseThrow();
        handle.connection.handleContainerClick((ServerboundContainerClickPacket) constructor.newInstance(handle.containerMenu.containerId,
                handle.containerMenu.getStateId(), (short) slot, (byte) 0, kind, new Int2ObjectOpenHashMap<>(), HashedStack.EMPTY));
    }

    private static ServerPlayer handle(Player player) {
        return ((CraftPlayer) player).getHandle();
    }
}
